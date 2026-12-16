package com.christmastogether.be.service;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.card.CardRequest;
import com.christmastogether.be.dto.photo.PhotoDeleteResponse;
import com.christmastogether.be.dto.photo.PhotoDto;
import com.christmastogether.be.dto.photo.PhotoMutationResponse;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.repository.GreetingCardRepository;
import com.christmastogether.be.repository.PhotoRepository;
import com.christmastogether.be.repository.SharedTreeRepository;
import com.christmastogether.be.repository.UserRepository;
import com.christmastogether.be.service.storage.ObjectStorageService;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Integration test chạy trên MySQL thật (chỉ kích hoạt khi có TEST_DB_URL trỏ tới database test riêng),
 * mock ObjectStorageService để không gọi mạng R2 thật.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
@TestPropertySource(properties = {
        "spring.datasource.url=${TEST_DB_URL}",
        "spring.datasource.username=${TEST_DB_USERNAME}",
        "spring.datasource.password=${TEST_DB_PASSWORD}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class PhotoConcurrencyIntegrationTest {

    @Autowired
    private PhotoService photoService;

    @Autowired
    private GreetingCardService greetingCardService;

    @Autowired
    private TreeService treeService;

    @Autowired
    private SharedTreeRepository sharedTreeRepository;

    @Autowired
    private PhotoRepository photoRepository;

    @Autowired
    private GreetingCardRepository greetingCardRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ObjectStorageService objectStorageService;

    private byte[] validPngBytes;

    @BeforeEach
    void setUp() throws Exception {
        BufferedImage img = new BufferedImage(12, 12, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 12, 12);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        validPngBytes = out.toByteArray();

        when(objectStorageService.uploadObject(anyString(), any(), anyString()))
                .thenAnswer(inv -> "https://cdn.example.com/" + inv.getArgument(0, String.class));
    }

    @Test
    void concurrentUploadGarlandPhotosShouldNotDeadlockAndIncrementSyncVersionExactly() throws Exception {
        SharedTree tree = treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            long initialVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();
            long initialCount = photoRepository.countByTreeIdAndUsageType(tree.getId(), PhotoUsageType.GARLAND);

            int threads = 12;
            CountDownLatch readyLatch = new CountDownLatch(threads);
            CountDownLatch startLatch = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(threads);

            try {
                List<Future<PhotoMutationResponse>> futures = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    final int idx = i;
                    Callable<PhotoMutationResponse> task = () -> {
                        readyLatch.countDown();
                        startLatch.await();
                        MockMultipartFile file = new MockMultipartFile(
                                "file", "g-" + idx + ".png", "image/png", validPngBytes
                        );
                        return photoService.uploadPhoto(file, PhotoUsageType.GARLAND, "Cap #" + idx, idx, testUser.getId());
                    };
                    futures.add(executor.submit(task));
                }

                readyLatch.await();
                startLatch.countDown();

                Set<Long> versions = new HashSet<>();
                for (Future<PhotoMutationResponse> future : futures) {
                    versions.add(future.get().syncVersion());
                }

                assertEquals(threads, versions.size());
                long finalVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                        .orElseThrow().getSyncVersion();
                long finalCount = photoRepository.countByTreeIdAndUsageType(tree.getId(), PhotoUsageType.GARLAND);

                assertEquals(initialVersion + threads, finalVersion);
                assertEquals(initialCount + threads, finalCount);
            } finally {
                executor.shutdownNow();
            }
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void failedDbInsertAfterR2UploadShouldRollbackAndCompensateDeleteObject() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            long beforeVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();

            // imageUrl vượt quá VARCHAR(1000) trong MySQL -> saveAndFlush ném DataAccessException
            when(objectStorageService.uploadObject(anyString(), any(), anyString()))
                    .thenReturn("https://cdn.example.com/" + "a".repeat(1050));

            MockMultipartFile file = new MockMultipartFile("file", "fail.png", "image/png", validPngBytes);
            assertThrows(DataAccessException.class, () ->
                    photoService.uploadPhoto(file, PhotoUsageType.GARLAND, "Should rollback", 1, testUser.getId()));

            long afterVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();
            assertEquals(beforeVersion, afterVersion);
            verify(objectStorageService, times(1)).deleteObject(anyString());
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void deletingPhotoAttachedToCardShouldUnlinkCardAndPreserveCard() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            MockMultipartFile file = new MockMultipartFile("file", "card.png", "image/png", validPngBytes);
            Long photoId = photoService.uploadPhoto(file, PhotoUsageType.CARD_ATTACHMENT, null, null, testUser.getId())
                    .photo().id();

            Long cardId = greetingCardService.createCard(
                    new CardRequest(
                            "CLASSIC_WARM", "With Photo", "Wish", "Tester", photoId,
                            0.5, 2.0, 0.5, 0.0, 0.0, 1.0
                    ),
                    testUser.getId()
            ).card().id();

            long versionBeforeDelete = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();

            PhotoDeleteResponse deleteRes = photoService.deletePhoto(photoId, testUser.getId());
            assertEquals(photoId, deleteRes.deletedId());
            assertEquals(versionBeforeDelete + 1, deleteRes.syncVersion());

            assertFalse(photoRepository.findById(photoId).isPresent());
            var cardAfter = greetingCardRepository.findWithUserAndPhotoById(cardId).orElseThrow();
            assertNull(cardAfter.getPhoto());
            verify(objectStorageService, times(1)).deleteObjectWithRetry(anyString(), eq(3));
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void listMyPhotosShouldReturnOnlyCurrentUserPhotos() {
        treeService.ensureMainTreeExists();
        User userA = createTestUser();
        User userB = createTestUser();

        try {
            MockMultipartFile file = new MockMultipartFile("file", "p.png", "image/png", validPngBytes);
            Long photoA = photoService.uploadPhoto(file, PhotoUsageType.CARD_ATTACHMENT, "A", null, userA.getId())
                    .photo().id();
            Long photoB = photoService.uploadPhoto(file, PhotoUsageType.CARD_ATTACHMENT, "B", null, userB.getId())
                    .photo().id();

            PageResponse<PhotoDto> listA = photoService.listMyPhotos(userA.getId(), PhotoUsageType.CARD_ATTACHMENT, 0, 20);
            assertEquals(1, listA.items().size());
            assertEquals(photoA, listA.items().getFirst().id());
            assertTrue(listA.items().stream().noneMatch(p -> p.id().equals(photoB)));
        } finally {
            cleanupTestUserData(userA.getId());
            cleanupTestUserData(userB.getId());
        }
    }

    private User createTestUser() {
        User user = new User();
        user.setEmail("photo-test-" + UUID.randomUUID() + "@test.local");
        user.setDisplayName("Photo Test User");
        user.setRole(UserRole.USER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        return userRepository.saveAndFlush(user);
    }

    private void cleanupTestUserData(Long userId) {
        jdbcTemplate.update("DELETE FROM greeting_cards WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM photos WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }
}
