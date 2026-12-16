package com.christmastogether.be.service;

import com.christmastogether.be.dto.tree.TreeResponse;
import com.christmastogether.be.dto.tree.TreeSyncStatusResponse;
import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.GreetingCard;
import com.christmastogether.be.entity.MaterialType;
import com.christmastogether.be.entity.Ornament;
import com.christmastogether.be.entity.Photo;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.event.TreeUpdatedEvent;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.GreetingCardRepository;
import com.christmastogether.be.repository.OrnamentRepository;
import com.christmastogether.be.repository.PhotoRepository;
import com.christmastogether.be.repository.SharedTreeRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TreeServiceTest {

    @Mock
    private SharedTreeRepository sharedTreeRepository;

    @Mock
    private OrnamentRepository ornamentRepository;

    @Mock
    private GreetingCardRepository greetingCardRepository;

    @Mock
    private PhotoRepository photoRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private TreeService treeService;

    @BeforeEach
    void setUp() {
        TransactionOperations directTx = TransactionOperations.withoutTransaction();
        treeService = new TreeService(
                sharedTreeRepository,
                ornamentRepository,
                greetingCardRepository,
                photoRepository,
                eventPublisher,
                directTx,
                directTx
        );
    }

    @Test
    void getTreeShouldReturnTreeDataWithoutIncrementingVersion() {
        SharedTree tree = createMainTree(1L, 5L, true);
        User owner = createOwner(10L, "Thanh");

        Ornament ornament = new Ornament();
        ReflectionTestUtils.setField(ornament, "id", 100L);
        ornament.setTree(tree);
        ornament.setUser(owner);
        ornament.setDesignMode(DesignMode.PRESET);
        ornament.setPresetCode("RED_GOLD");
        ornament.setPrimaryColor("#b91c1c");
        ornament.setMaterialType(MaterialType.GLASS);
        ornament.setPositionX(0.5);
        ornament.setPositionY(2.1);
        ornament.setPositionZ(0.8);
        ornament.setNormalX(0.0);
        ornament.setNormalY(0.0);
        ornament.setNormalZ(1.0);

        Photo cardPhoto = new Photo();
        ReflectionTestUtils.setField(cardPhoto, "id", 200L);
        cardPhoto.setImageUrl("https://cdn.example.com/card.webp");

        GreetingCard card = new GreetingCard();
        ReflectionTestUtils.setField(card, "id", 300L);
        card.setTree(tree);
        card.setUser(owner);
        card.setPhoto(cardPhoto);
        card.setTemplateCode("CLASSIC");
        card.setTitle("Merry Christmas");
        card.setContent("Secret long content");
        card.setPositionX(-0.4);
        card.setPositionY(1.8);
        card.setPositionZ(0.9);
        card.setNormalX(0.0);
        card.setNormalY(0.0);
        card.setNormalZ(1.0);

        Photo garlandPhoto = new Photo();
        ReflectionTestUtils.setField(garlandPhoto, "id", 400L);
        garlandPhoto.setTree(tree);
        garlandPhoto.setUser(owner);
        garlandPhoto.setUsageType(PhotoUsageType.GARLAND);
        garlandPhoto.setImageUrl("https://cdn.example.com/garland.webp");
        garlandPhoto.setStorageKey("internal/secret/key.webp");
        garlandPhoto.setCaption("Winter 2026");

        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(tree));
        when(ornamentRepository.findByTreeIdOrderByCreatedAtDescIdDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ornament)));
        when(greetingCardRepository.findByTreeIdOrderByCreatedAtDescIdDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(card)));
        when(photoRepository.findByTreeIdAndUsageTypeOrderByDisplayOrderAscCreatedAtDescIdDesc(
                eq(1L), eq(PhotoUsageType.GARLAND), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(garlandPhoto)));

        TreeResponse response = treeService.getTree();

        assertEquals("MAIN_TREE", response.tree().code());
        assertEquals(5L, response.tree().syncVersion());
        assertEquals(1, response.ornaments().size());
        assertEquals("Thanh", response.ornaments().getFirst().owner().displayName());
        assertEquals(1, response.cards().size());
        assertEquals("https://cdn.example.com/card.webp", response.cards().getFirst().photoUrl());
        assertEquals(1, response.garlandPhotos().size());
        assertFalse(response.hasMoreOrnaments());

        verify(sharedTreeRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void getTreeShouldThrowNotFoundWhenMainTreeIsMissingOrInactive() {
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.empty());

        BusinessException missingEx = assertThrows(BusinessException.class, () -> treeService.getTree());
        assertEquals(ErrorCode.NOT_FOUND, missingEx.getErrorCode());

        SharedTree inactive = createMainTree(1L, 0L, false);
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(inactive));

        BusinessException inactiveEx = assertThrows(BusinessException.class, () -> treeService.getTree());
        assertEquals(ErrorCode.NOT_FOUND, inactiveEx.getErrorCode());
    }

    @Test
    void getSyncStatusShouldReturnCodeVersionAndTimestamp() {
        SharedTree tree = createMainTree(1L, 12L, true);
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(tree));

        TreeSyncStatusResponse response = treeService.getSyncStatus();

        assertEquals("MAIN_TREE", response.code());
        assertEquals(12L, response.syncVersion());
        assertNotNull(response.serverTimestamp());
    }

    @Test
    void ensureMainTreeExistsShouldNotCreateWhenAlreadyExists() {
        SharedTree existing = createMainTree(1L, 3L, true);
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(existing));

        SharedTree result = treeService.ensureMainTreeExists();

        assertEquals(1L, result.getId());
        verify(sharedTreeRepository, never()).saveAndFlush(any());
    }

    @Test
    void ensureMainTreeExistsShouldCreateWhenMissing() {
        SharedTree created = createMainTree(1L, 0L, true);
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.empty());
        when(sharedTreeRepository.saveAndFlush(any(SharedTree.class))).thenReturn(created);

        SharedTree result = treeService.ensureMainTreeExists();

        assertEquals(1L, result.getId());
        verify(sharedTreeRepository).saveAndFlush(any(SharedTree.class));
    }

    @Test
    void ensureMainTreeExistsShouldReturnCommittedRecordWhenLosingConcurrentRace() {
        SharedTree winnerRecord = createMainTree(1L, 0L, true);
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winnerRecord));
        when(sharedTreeRepository.saveAndFlush(any(SharedTree.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry 'MAIN_TREE'"));

        SharedTree result = treeService.ensureMainTreeExists();

        assertEquals(1L, result.getId());
    }

    @Test
    void ensureMainTreeExistsShouldPreserveOriginalExceptionWhenFallbackNotFound() {
        DataIntegrityViolationException rootCause =
                new DataIntegrityViolationException("Other constraint violation");
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.empty());
        when(sharedTreeRepository.saveAndFlush(any(SharedTree.class))).thenThrow(rootCause);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> treeService.ensureMainTreeExists());
        assertSame(rootCause, ex.getCause());
    }

    @Test
    void ensureMainTreeExistsShouldNotSwallowNonDuplicateDatabaseErrors() {
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.empty());
        when(sharedTreeRepository.saveAndFlush(any(SharedTree.class)))
                .thenThrow(new DataAccessResourceFailureException("MySQL connection lost"));

        assertThrows(DataAccessResourceFailureException.class,
                () -> treeService.ensureMainTreeExists());
    }

    @Test
    void incrementSyncVersionShouldUsePessimisticLockAndPublishEvent() {
        SharedTree tree = createMainTree(1L, 4L, true);
        when(sharedTreeRepository.findByCodeForUpdate(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(tree));
        when(sharedTreeRepository.save(tree)).thenReturn(tree);

        Long newVersion = treeService.incrementSyncVersion("ORNAMENT_CREATED");

        assertEquals(5L, newVersion);
        assertEquals(5L, tree.getSyncVersion());

        ArgumentCaptor<TreeUpdatedEvent> eventCaptor = ArgumentCaptor.forClass(TreeUpdatedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertEquals("MAIN_TREE", eventCaptor.getValue().treeCode());
        assertEquals(5L, eventCaptor.getValue().syncVersion());
        assertEquals("ORNAMENT_CREATED", eventCaptor.getValue().changeType());
    }

    private SharedTree createMainTree(Long id, Long syncVersion, boolean active) {
        SharedTree tree = new SharedTree();
        ReflectionTestUtils.setField(tree, "id", id);
        tree.setCode(TreeService.MAIN_TREE_CODE);
        tree.setName("Christmas Together Community Tree");
        tree.setSyncVersion(syncVersion);
        tree.setActive(active);
        return tree;
    }

    private User createOwner(Long id, String displayName) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail("secret@example.com");
        user.setPasswordHash("$2a$10$secretHash");
        user.setDisplayName(displayName);
        return user;
    }
}
