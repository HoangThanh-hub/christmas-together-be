package com.christmastogether.be.service;

import com.christmastogether.be.common.ImageValidator;
import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.photo.PhotoDeleteResponse;
import com.christmastogether.be.dto.photo.PhotoDto;
import com.christmastogether.be.dto.photo.PhotoMutationResponse;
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
import com.christmastogether.be.service.storage.ObjectStorageService;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PhotoServiceTest {

    @Mock
    private PhotoRepository photoRepository;

    @Mock
    private GreetingCardRepository greetingCardRepository;

    @Mock
    private SharedTreeRepository sharedTreeRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TreeService treeService;

    @Mock
    private ObjectStorageService objectStorageService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private PhotoService photoService;

    private User activeUser;
    private User otherUser;
    private SharedTree mainTree;
    private byte[] validPngBytes;

    @BeforeEach
    void setUp() throws Exception {
        lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());

        photoService = new PhotoService(
                photoRepository,
                greetingCardRepository,
                sharedTreeRepository,
                userRepository,
                treeService,
                objectStorageService,
                transactionManager,
                ImageValidator.DEFAULT_MAX_FILE_SIZE_BYTES
        );

        activeUser = createUser(1L, "user1@example.com", "Thanh", UserStatus.ACTIVE);
        otherUser = createUser(2L, "user2@example.com", "Other", UserStatus.ACTIVE);

        mainTree = new SharedTree();
        ReflectionTestUtils.setField(mainTree, "id", 10L);
        mainTree.setCode(TreeService.MAIN_TREE_CODE);
        mainTree.setActive(true);
        mainTree.setSyncVersion(1L);

        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        validPngBytes = out.toByteArray();
    }

    @Test
    void uploadGarlandPhotoShouldUploadToR2SaveMetadataAndIncrementSyncVersion() {
        MockMultipartFile file = new MockMultipartFile("file", "mem.png", "image/png", validPngBytes);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(objectStorageService.uploadObject(anyString(), any(), eq("image/png")))
                .thenReturn("https://cdn.example.com/photos/garland/x.png");
        when(treeService.incrementSyncVersion("PHOTO_GARLAND_ADDED")).thenReturn(5L);
        when(photoRepository.saveAndFlush(any(Photo.class))).thenAnswer(inv -> {
            Photo p = inv.getArgument(0);
            ReflectionTestUtils.setField(p, "id", 100L);
            ReflectionTestUtils.setField(p, "createdAt", Instant.now());
            return p;
        });

        PhotoMutationResponse response = photoService.uploadPhoto(file, PhotoUsageType.GARLAND, "Kỷ niệm", 1, 1L);

        assertEquals(100L, response.photo().id());
        assertEquals(PhotoUsageType.GARLAND, response.photo().usageType());
        assertEquals(5L, response.syncVersion());
        assertEquals(16, response.photo().width());
        verify(treeService, times(1)).incrementSyncVersion("PHOTO_GARLAND_ADDED");
    }

    @Test
    void uploadCardAttachmentShouldNotIncrementSyncVersion() {
        MockMultipartFile file = new MockMultipartFile("file", "card.png", "image/png", validPngBytes);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(objectStorageService.uploadObject(anyString(), any(), eq("image/png")))
                .thenReturn("https://cdn.example.com/photos/card_attachment/x.png");
        when(photoRepository.saveAndFlush(any(Photo.class))).thenAnswer(inv -> {
            Photo p = inv.getArgument(0);
            ReflectionTestUtils.setField(p, "id", 101L);
            return p;
        });

        PhotoMutationResponse response = photoService.uploadPhoto(file, PhotoUsageType.CARD_ATTACHMENT, null, null, 1L);

        assertEquals(101L, response.photo().id());
        assertNull(response.syncVersion());
        verify(treeService, never()).incrementSyncVersion(anyString());
    }

    @Test
    void uploadShouldCompensateDeleteOnR2WhenDbSaveFails() {
        MockMultipartFile file = new MockMultipartFile("file", "mem.png", "image/png", validPngBytes);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)).thenReturn(Optional.of(mainTree));
        when(objectStorageService.uploadObject(anyString(), any(), eq("image/png")))
                .thenReturn("https://cdn.example.com/photos/garland/x.png");
        when(treeService.incrementSyncVersion("PHOTO_GARLAND_ADDED")).thenReturn(5L);
        when(photoRepository.saveAndFlush(any(Photo.class))).thenThrow(new IllegalStateException("DB error"));

        assertThrows(IllegalStateException.class, () ->
                photoService.uploadPhoto(file, PhotoUsageType.GARLAND, null, null, 1L));

        verify(objectStorageService, times(1)).deleteObject(anyString());
    }

    @Test
    void deleteGarlandPhotoShouldIncrementSyncVersionAndDeleteR2AfterCommit() {
        Photo photo = createPhoto(50L, activeUser, PhotoUsageType.GARLAND, "photos/garland/50.png");
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(photoRepository.findWithUserById(50L)).thenReturn(Optional.of(photo));
        when(treeService.incrementSyncVersion("PHOTO_GARLAND_DELETED")).thenReturn(11L);

        PhotoDeleteResponse response = photoService.deletePhoto(50L, 1L);

        assertEquals(50L, response.deletedId());
        assertEquals(11L, response.syncVersion());
        verify(photoRepository).delete(photo);
        verify(objectStorageService).deleteObjectWithRetry("photos/garland/50.png", 3);
    }

    @Test
    void deleteAttachedCardPhotoShouldUnlinkCardAndIncrementSyncVersion() {
        Photo photo = createPhoto(60L, activeUser, PhotoUsageType.CARD_ATTACHMENT, "photos/card/60.png");
        GreetingCard card = new GreetingCard();
        ReflectionTestUtils.setField(card, "id", 200L);
        card.setPhoto(photo);

        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(photoRepository.findWithUserById(60L)).thenReturn(Optional.of(photo));
        when(greetingCardRepository.findByPhotoId(60L)).thenReturn(Optional.of(card));
        when(treeService.incrementSyncVersion("CARD_UPDATED")).thenReturn(12L);

        PhotoDeleteResponse response = photoService.deletePhoto(60L, 1L);

        assertNull(card.getPhoto());
        assertEquals(12L, response.syncVersion());
        verify(greetingCardRepository).saveAndFlush(card);
        verify(photoRepository).delete(photo);
        verify(objectStorageService).deleteObjectWithRetry("photos/card/60.png", 3);
    }

    @Test
    void deleteUnattachedCardPhotoShouldNotIncrementSyncVersion() {
        Photo photo = createPhoto(61L, activeUser, PhotoUsageType.CARD_ATTACHMENT, "photos/card/61.png");
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(photoRepository.findWithUserById(61L)).thenReturn(Optional.of(photo));
        when(greetingCardRepository.findByPhotoId(61L)).thenReturn(Optional.empty());

        PhotoDeleteResponse response = photoService.deletePhoto(61L, 1L);

        assertNull(response.syncVersion());
        verify(treeService, never()).incrementSyncVersion(anyString());
        verify(photoRepository).delete(photo);
        verify(objectStorageService).deleteObjectWithRetry("photos/card/61.png", 3);
    }

    @Test
    void deleteShouldForbidOtherOwnerAndRejectLockedUser() {
        Photo otherPhoto = createPhoto(70L, otherUser, PhotoUsageType.GARLAND, "photos/garland/70.png");
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(photoRepository.findWithUserById(70L)).thenReturn(Optional.of(otherPhoto));

        BusinessException forbiddenEx = assertThrows(BusinessException.class, () ->
                photoService.deletePhoto(70L, 1L));
        assertEquals(ErrorCode.FORBIDDEN, forbiddenEx.getErrorCode());

        User lockedUser = createUser(3L, "locked@example.com", "Locked", UserStatus.LOCKED);
        when(userRepository.findById(3L)).thenReturn(Optional.of(lockedUser));
        BusinessException lockedEx = assertThrows(BusinessException.class, () ->
                photoService.deletePhoto(70L, 3L));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, lockedEx.getErrorCode());

        verify(objectStorageService, never()).deleteObjectWithRetry(anyString(), anyInt());
    }

    @Test
    void listMyPhotosShouldFilterByOwnerAndOptionalUsageType() {
        Photo ownPhoto = createPhoto(80L, activeUser, PhotoUsageType.CARD_ATTACHMENT, "photos/card/80.png");
        PageRequest pageable = PageRequest.of(0, 20);
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser));
        when(photoRepository.findByUserIdAndUsageTypeOrderByCreatedAtDescIdDesc(1L, PhotoUsageType.CARD_ATTACHMENT, pageable))
                .thenReturn(new PageImpl<>(List.of(ownPhoto), pageable, 1));

        PageResponse<PhotoDto> page = photoService.listMyPhotos(1L, PhotoUsageType.CARD_ATTACHMENT, 0, 20);

        assertEquals(1, page.items().size());
        assertEquals(80L, page.items().getFirst().id());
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

    private Photo createPhoto(Long id, User owner, PhotoUsageType usageType, String storageKey) {
        Photo photo = new Photo();
        ReflectionTestUtils.setField(photo, "id", id);
        ReflectionTestUtils.setField(photo, "createdAt", Instant.now());
        photo.setTree(mainTree);
        photo.setUser(owner);
        photo.setUsageType(usageType);
        photo.setImageUrl("https://cdn.example.com/" + storageKey);
        photo.setStorageKey(storageKey);
        photo.setMimeType("image/png");
        photo.setFileSize(1024L);
        return photo;
    }
}
