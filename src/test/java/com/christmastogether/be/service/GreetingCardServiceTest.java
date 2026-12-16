package com.christmastogether.be.service;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.card.CardDeleteResponse;
import com.christmastogether.be.dto.card.CardDetailDto;
import com.christmastogether.be.dto.card.CardMutationResponse;
import com.christmastogether.be.dto.card.CardRequest;
import com.christmastogether.be.dto.tree.CardSummaryDto;
import com.christmastogether.be.entity.GreetingCard;
import com.christmastogether.be.entity.Photo;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.GreetingCardRepository;
import com.christmastogether.be.repository.PhotoRepository;
import com.christmastogether.be.repository.SharedTreeRepository;
import com.christmastogether.be.repository.UserRepository;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GreetingCardServiceTest {

    @Mock
    private GreetingCardRepository greetingCardRepository;

    @Mock
    private PhotoRepository photoRepository;

    @Mock
    private SharedTreeRepository sharedTreeRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TreeService treeService;

    @InjectMocks
    private GreetingCardService greetingCardService;

    private User activeUser;
    private User otherUser;
    private SharedTree mainTree;

    @BeforeEach
    void setUp() {
        activeUser = createUser(1L, "user1@example.com", "Thanh", UserStatus.ACTIVE);
        otherUser = createUser(2L, "user2@example.com", "Other", UserStatus.ACTIVE);

        mainTree = new SharedTree();
        ReflectionTestUtils.setField(mainTree, "id", 10L);
        mainTree.setCode(TreeService.MAIN_TREE_CODE);
        mainTree.setName("Christmas Together Community Tree");
        mainTree.setActive(true);
        mainTree.setSyncVersion(1L);
    }

    @Test
    void createCardWithoutPhotoShouldLockTreeBeforeSaveAndIncrementSyncVersionOnce() {
        CardRequest request = validRequest(null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(treeService.incrementSyncVersion("CARD_CREATED")).thenReturn(2L);
        when(greetingCardRepository.saveAndFlush(any(GreetingCard.class))).thenAnswer(inv -> {
            GreetingCard card = inv.getArgument(0);
            ReflectionTestUtils.setField(card, "id", 100L);
            ReflectionTestUtils.setField(card, "createdAt", Instant.now());
            ReflectionTestUtils.setField(card, "updatedAt", Instant.now());
            return card;
        });

        CardMutationResponse response = greetingCardService.createCard(request, 1L);

        assertEquals(100L, response.card().id());
        assertNull(response.card().photoId());
        assertEquals("Chúc Giáng sinh an lành!", response.card().content());
        assertEquals(2L, response.syncVersion());
        assertEquals(0.6, response.card().coordinates().normalX(), 1e-6);
        assertEquals(0.8, response.card().coordinates().normalZ(), 1e-6);

        InOrder order = inOrder(treeService, greetingCardRepository);
        order.verify(treeService, times(1)).incrementSyncVersion("CARD_CREATED");
        order.verify(greetingCardRepository).saveAndFlush(any(GreetingCard.class));
    }

    @Test
    void createCardWithOwnCardAttachmentPhotoShouldSucceed() {
        Photo photo = createPhoto(50L, activeUser, PhotoUsageType.CARD_ATTACHMENT);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(photoRepository.findById(50L)).thenReturn(Optional.of(photo));
        when(greetingCardRepository.findByPhotoId(50L)).thenReturn(Optional.empty());
        when(treeService.incrementSyncVersion("CARD_CREATED")).thenReturn(3L);
        when(greetingCardRepository.saveAndFlush(any(GreetingCard.class))).thenAnswer(inv -> {
            GreetingCard card = inv.getArgument(0);
            ReflectionTestUtils.setField(card, "id", 101L);
            return card;
        });

        CardMutationResponse response = greetingCardService.createCard(validRequest(50L), 1L);

        assertEquals(50L, response.card().photoId());
        assertEquals("https://cdn.example.com/50.webp", response.card().photoUrl());
        assertEquals(3L, response.syncVersion());
    }

    @Test
    void createCardShouldRejectMissingOtherOrWrongUsagePhoto() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));

        when(photoRepository.findById(999L)).thenReturn(Optional.empty());
        BusinessException missingEx = assertThrows(BusinessException.class, () ->
                greetingCardService.createCard(validRequest(999L), 1L));
        assertEquals(ErrorCode.NOT_FOUND, missingEx.getErrorCode());

        Photo otherPhoto = createPhoto(51L, otherUser, PhotoUsageType.CARD_ATTACHMENT);
        when(photoRepository.findById(51L)).thenReturn(Optional.of(otherPhoto));
        BusinessException forbiddenEx = assertThrows(BusinessException.class, () ->
                greetingCardService.createCard(validRequest(51L), 1L));
        assertEquals(ErrorCode.FORBIDDEN, forbiddenEx.getErrorCode());

        Photo garlandPhoto = createPhoto(52L, activeUser, PhotoUsageType.GARLAND);
        when(photoRepository.findById(52L)).thenReturn(Optional.of(garlandPhoto));
        BusinessException usageEx = assertThrows(BusinessException.class, () ->
                greetingCardService.createCard(validRequest(52L), 1L));
        assertEquals(ErrorCode.VALIDATION_ERROR, usageEx.getErrorCode());

        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void createCardShouldReturnConflictWhenPhotoAlreadyAttachedToAnotherCard() {
        Photo photo = createPhoto(50L, activeUser, PhotoUsageType.CARD_ATTACHMENT);
        GreetingCard existing = createCardEntity(200L, activeUser, photo);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(photoRepository.findById(50L)).thenReturn(Optional.of(photo));
        when(greetingCardRepository.findByPhotoId(50L)).thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                greetingCardService.createCard(validRequest(50L), 1L));

        assertEquals(ErrorCode.CONFLICT, ex.getErrorCode());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void saveShouldMapOnlyUkGreetingCardsPhotoConstraintToConflict() {
        Photo photo = createPhoto(50L, activeUser, PhotoUsageType.CARD_ATTACHMENT);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(photoRepository.findById(50L)).thenReturn(Optional.of(photo));
        when(greetingCardRepository.findByPhotoId(50L)).thenReturn(Optional.empty());
        when(treeService.incrementSyncVersion("CARD_CREATED")).thenReturn(4L);

        ConstraintViolationException photoConstraint = new ConstraintViolationException(
                "Duplicate entry", new SQLException("Duplicate entry for key 'uk_greeting_cards_photo'"),
                "uk_greeting_cards_photo"
        );
        when(greetingCardRepository.saveAndFlush(any(GreetingCard.class)))
                .thenThrow(new DataIntegrityViolationException("Constraint", photoConstraint));

        BusinessException conflictEx = assertThrows(BusinessException.class, () ->
                greetingCardService.createCard(validRequest(50L), 1L));
        assertEquals(ErrorCode.CONFLICT, conflictEx.getErrorCode());

        ConstraintViolationException otherConstraint = new ConstraintViolationException(
                "Data too long", new SQLException("Data too long for column 'template_code'"),
                "other_constraint"
        );
        when(greetingCardRepository.saveAndFlush(any(GreetingCard.class)))
                .thenThrow(new DataIntegrityViolationException("Other DB error", otherConstraint));

        assertThrows(DataIntegrityViolationException.class, () ->
                greetingCardService.createCard(validRequest(50L), 1L));
    }

    @Test
    void createCardShouldRejectLockedOrDisabledUser() {
        User locked = createUser(3L, "locked@example.com", "Locked", UserStatus.LOCKED);
        when(userRepository.findById(3L)).thenReturn(Optional.of(locked));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                greetingCardService.createCard(validRequest(null), 3L));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, ex.getErrorCode());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void listAndGetDetailShouldWorkWithoutIncrementingSyncVersion() {
        GreetingCard card = createCardEntity(11L, activeUser, null);
        PageRequest pageable = PageRequest.of(0, 20);
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(greetingCardRepository.findByTreeIdOrderByCreatedAtDescIdDesc(10L, pageable))
                .thenReturn(new PageImpl<>(List.of(card), pageable, 1));
        when(greetingCardRepository.findWithUserAndPhotoById(11L)).thenReturn(Optional.of(card));

        PageResponse<CardSummaryDto> page = greetingCardService.listCards(0, 20);
        CardDetailDto detail = greetingCardService.getCardDetail(11L);

        assertEquals(1, page.items().size());
        assertEquals(11L, detail.id());
        assertEquals("Chúc Giáng sinh an lành!", detail.content());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void updateCardShouldAllowKeepingOwnPhotoOrDetachingPhoto() {
        Photo photo = createPhoto(50L, activeUser, PhotoUsageType.CARD_ATTACHMENT);
        GreetingCard existing = createCardEntity(55L, activeUser, photo);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(greetingCardRepository.findWithUserAndPhotoById(55L)).thenReturn(Optional.of(existing));
        when(photoRepository.findById(50L)).thenReturn(Optional.of(photo));
        when(greetingCardRepository.findByPhotoId(50L)).thenReturn(Optional.of(existing));
        when(treeService.incrementSyncVersion("CARD_UPDATED")).thenReturn(8L);
        when(greetingCardRepository.saveAndFlush(any(GreetingCard.class))).thenAnswer(inv -> inv.getArgument(0));

        CardMutationResponse keepPhotoRes = greetingCardService.updateCard(55L, validRequest(50L), 1L);
        assertEquals(50L, keepPhotoRes.card().photoId());
        assertEquals(8L, keepPhotoRes.syncVersion());

        when(treeService.incrementSyncVersion("CARD_UPDATED")).thenReturn(9L);
        CardMutationResponse detachPhotoRes = greetingCardService.updateCard(55L, validRequest(null), 1L);
        assertNull(detachPhotoRes.card().photoId());
        assertEquals(9L, detachPhotoRes.syncVersion());
    }

    @Test
    void updateAndDeleteShouldForbidOtherOwner() {
        GreetingCard otherCard = createCardEntity(77L, otherUser, null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(greetingCardRepository.findWithUserAndPhotoById(77L)).thenReturn(Optional.of(otherCard));

        BusinessException updateEx = assertThrows(BusinessException.class, () ->
                greetingCardService.updateCard(77L, validRequest(null), 1L));
        assertEquals(ErrorCode.FORBIDDEN, updateEx.getErrorCode());

        BusinessException deleteEx = assertThrows(BusinessException.class, () ->
                greetingCardService.deleteCard(77L, 1L));
        assertEquals(ErrorCode.FORBIDDEN, deleteEx.getErrorCode());

        verify(treeService, never()).incrementSyncVersion(anyString());
        verify(greetingCardRepository, never()).delete(any());
    }

    @Test
    void deleteCardShouldLockTreeBeforeDeleting() {
        GreetingCard ownCard = createCardEntity(88L, activeUser, null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(greetingCardRepository.findWithUserAndPhotoById(88L)).thenReturn(Optional.of(ownCard));
        when(treeService.incrementSyncVersion("CARD_DELETED")).thenReturn(15L);

        CardDeleteResponse response = greetingCardService.deleteCard(88L, 1L);

        assertEquals(88L, response.deletedId());
        assertEquals(15L, response.syncVersion());
        InOrder order = inOrder(treeService, greetingCardRepository);
        order.verify(treeService, times(1)).incrementSyncVersion("CARD_DELETED");
        order.verify(greetingCardRepository).delete(ownCard);
    }

    private CardRequest validRequest(Long photoId) {
        return new CardRequest(
                "CLASSIC_WARM",
                "Gửi bạn",
                "Chúc Giáng sinh an lành!",
                "Thanh",
                photoId,
                0.5, 2.0, 0.5,
                3.0, 0.0, 4.0
        );
    }

    private User createUser(Long id, String email, String displayName, UserStatus status) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setDisplayName(displayName);
        user.setStatus(status);
        user.setRole(UserRole.USER);
        return user;
    }

    private Photo createPhoto(Long id, User owner, PhotoUsageType usageType) {
        Photo photo = new Photo();
        ReflectionTestUtils.setField(photo, "id", id);
        photo.setTree(mainTree);
        photo.setUser(owner);
        photo.setUsageType(usageType);
        photo.setImageUrl("https://cdn.example.com/" + id + ".webp");
        photo.setStorageKey("cards/" + id + ".webp");
        photo.setMimeType("image/webp");
        photo.setFileSize(1024L);
        return photo;
    }

    private GreetingCard createCardEntity(Long id, User owner, Photo photo) {
        GreetingCard card = new GreetingCard();
        ReflectionTestUtils.setField(card, "id", id);
        ReflectionTestUtils.setField(card, "createdAt", Instant.now());
        ReflectionTestUtils.setField(card, "updatedAt", Instant.now());
        card.setTree(mainTree);
        card.setUser(owner);
        card.setPhoto(photo);
        card.setTemplateCode("CLASSIC_WARM");
        card.setTitle("Gửi bạn");
        card.setContent("Chúc Giáng sinh an lành!");
        card.setSenderName("Thanh");
        card.setPositionX(0.5);
        card.setPositionY(2.0);
        card.setPositionZ(0.5);
        card.setNormalX(0.0);
        card.setNormalY(0.0);
        card.setNormalZ(1.0);
        return card;
    }
}
