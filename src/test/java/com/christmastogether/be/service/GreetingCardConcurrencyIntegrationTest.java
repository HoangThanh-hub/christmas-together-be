package com.christmastogether.be.service;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.card.CardMutationResponse;
import com.christmastogether.be.dto.card.CardRequest;
import com.christmastogether.be.dto.tree.CardSummaryDto;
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
import java.sql.Timestamp;
import java.time.Instant;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration test chạy trên MySQL thật (chỉ kích hoạt khi có TEST_DB_URL trỏ tới database test riêng).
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
class GreetingCardConcurrencyIntegrationTest {

    @Autowired
    private GreetingCardService greetingCardService;

    @Autowired
    private TreeService treeService;

    @Autowired
    private SharedTreeRepository sharedTreeRepository;

    @Autowired
    private GreetingCardRepository greetingCardRepository;

    @Autowired
    private PhotoRepository photoRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void concurrentCreateCardsShouldNotDeadlockAndShouldIncrementSyncVersionExactly() throws Exception {
        SharedTree tree = treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            long initialSyncVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();
            long initialCount = greetingCardRepository.countByTreeId(tree.getId());

            int threads = 12;
            CountDownLatch readyLatch = new CountDownLatch(threads);
            CountDownLatch startLatch = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(threads);

            try {
                List<Future<CardMutationResponse>> futures = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    final int idx = i;
                    Callable<CardMutationResponse> task = () -> {
                        readyLatch.countDown();
                        startLatch.await();
                        return greetingCardService.createCard(
                                new CardRequest(
                                        "CLASSIC_WARM",
                                        "Card #" + idx,
                                        "Merry Christmas #" + idx,
                                        "Tester",
                                        null,
                                        -1.0 + (idx * 0.15),
                                        1.5 + (idx * 0.1),
                                        0.5,
                                        0.0, 0.0, 1.0
                                ),
                                testUser.getId()
                        );
                    };
                    futures.add(executor.submit(task));
                }

                readyLatch.await();
                startLatch.countDown();

                Set<Long> versions = new HashSet<>();
                for (Future<CardMutationResponse> future : futures) {
                    versions.add(future.get().syncVersion());
                }

                assertEquals(threads, versions.size());
                long finalSyncVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                        .orElseThrow().getSyncVersion();
                long finalCount = greetingCardRepository.countByTreeId(tree.getId());

                assertEquals(initialSyncVersion + threads, finalSyncVersion);
                assertEquals(initialCount + threads, finalCount);
            } finally {
                executor.shutdownNow();
            }
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void failedInsertShouldRollbackSyncVersionIncrementOnMySql() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            long beforeVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();

            // templateCode vượt quá VARCHAR(50) trong MySQL -> saveAndFlush ném DataAccessException sau khi incrementSyncVersion
            CardRequest oversizedTemplate = new CardRequest(
                    "T".repeat(60),
                    "Title",
                    "Content",
                    "Sender",
                    null,
                    0.5, 2.0, 0.5,
                    0.0, 0.0, 1.0
            );

            assertThrows(DataAccessException.class, () ->
                    greetingCardService.createCard(oversizedTemplate, testUser.getId()));

            long afterVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();
            assertEquals(beforeVersion, afterVersion);
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void twoCardsCompetingForSamePhotoShouldAllowOnlyOneAndKeepKeepingSamePhotoOnUpdate() throws Exception {
        SharedTree tree = treeService.ensureMainTreeExists();
        User testUser = createTestUser();
        Photo photo = createTestCardPhoto(tree, testUser);

        try {
            long initialVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();

            CountDownLatch readyLatch = new CountDownLatch(2);
            CountDownLatch startLatch = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(2);

            List<CardMutationResponse> successes = new ArrayList<>();
            List<BusinessException> conflicts = new ArrayList<>();

            try {
                List<Future<Object>> futures = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    final int idx = i;
                    futures.add(executor.submit(() -> {
                        readyLatch.countDown();
                        startLatch.await();
                        try {
                            return greetingCardService.createCard(
                                    new CardRequest(
                                            "CLASSIC_WARM",
                                            "Race #" + idx,
                                            "Content #" + idx,
                                            "Tester",
                                            photo.getId(),
                                            0.5, 2.0, 0.5,
                                            0.0, 0.0, 1.0
                                    ),
                                    testUser.getId()
                            );
                        } catch (BusinessException ex) {
                            return ex;
                        }
                    }));
                }

                readyLatch.await();
                startLatch.countDown();

                for (Future<Object> f : futures) {
                    Object res = f.get();
                    if (res instanceof CardMutationResponse ok) {
                        successes.add(ok);
                    } else if (res instanceof BusinessException be) {
                        conflicts.add(be);
                    }
                }
            } finally {
                executor.shutdownNow();
            }

            assertEquals(1, successes.size());
            assertEquals(1, conflicts.size());
            assertEquals(ErrorCode.CONFLICT, conflicts.getFirst().getErrorCode());

            long afterCreateVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();
            assertEquals(initialVersion + 1, afterCreateVersion);

            // Cập nhật chính thiệp đó và giữ nguyên photoId hiện tại phải thành công
            Long cardId = successes.getFirst().card().id();
            CardMutationResponse updatedSamePhoto = greetingCardService.updateCard(
                    cardId,
                    new CardRequest(
                            "CLASSIC_WARM",
                            "Updated title",
                            "Updated content",
                            "Tester",
                            photo.getId(),
                            0.6, 2.1, 0.5,
                            0.0, 0.0, 1.0
                    ),
                    testUser.getId()
            );
            assertEquals(photo.getId(), updatedSamePhoto.card().photoId());

            // Gỡ ảnh (photoId = null) phải thành công
            CardMutationResponse detached = greetingCardService.updateCard(
                    cardId,
                    new CardRequest(
                            "CLASSIC_WARM",
                            "Updated title",
                            "Updated content",
                            "Tester",
                            null,
                            0.6, 2.1, 0.5,
                            0.0, 0.0, 1.0
                    ),
                    testUser.getId()
            );
            assertNull(detached.card().photoId());
            assertTrue(detached.syncVersion() > afterCreateVersion);
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void paginationShouldRemainStableWhenMultipleCardsShareSameCreatedAt() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            List<Long> createdIds = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                CardRequest req = new CardRequest(
                        "CLASSIC_WARM", "Card #" + i, "Wish #" + i, "Tester", null,
                        0.2 * i, 2.0, 0.5, 0.0, 0.0, 1.0
                );
                createdIds.add(greetingCardService.createCard(req, testUser.getId()).card().id());
            }

            Timestamp fixedTime = Timestamp.from(Instant.parse("2030-01-01T00:00:00Z"));
            jdbcTemplate.update(
                    "UPDATE greeting_cards SET created_at = ? WHERE user_id = ?",
                    fixedTime, testUser.getId()
            );

            PageResponse<CardSummaryDto> page0 = greetingCardService.listCards(0, 2);
            PageResponse<CardSummaryDto> page1 = greetingCardService.listCards(1, 2);
            PageResponse<CardSummaryDto> page2 = greetingCardService.listCards(2, 2);

            List<Long> pagedIds = new ArrayList<>();
            page0.items().forEach(item -> pagedIds.add(item.id()));
            page1.items().forEach(item -> pagedIds.add(item.id()));
            page2.items().stream().limit(1).forEach(item -> pagedIds.add(item.id()));

            assertEquals(List.of(
                    createdIds.get(4),
                    createdIds.get(3),
                    createdIds.get(2),
                    createdIds.get(1),
                    createdIds.get(0)
            ), pagedIds);
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    private User createTestUser() {
        User user = new User();
        user.setEmail("card-test-" + UUID.randomUUID() + "@test.local");
        user.setDisplayName("Card Test User");
        user.setRole(UserRole.USER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        return userRepository.saveAndFlush(user);
    }

    private Photo createTestCardPhoto(SharedTree tree, User owner) {
        Photo photo = new Photo();
        photo.setTree(tree);
        photo.setUser(owner);
        photo.setUsageType(PhotoUsageType.CARD_ATTACHMENT);
        photo.setImageUrl("https://cdn.example.com/test-" + UUID.randomUUID() + ".webp");
        photo.setStorageKey("test/cards/" + UUID.randomUUID() + ".webp");
        photo.setMimeType("image/webp");
        photo.setFileSize(2048L);
        return photoRepository.saveAndFlush(photo);
    }

    private void cleanupTestUserData(Long userId) {
        jdbcTemplate.update("DELETE FROM greeting_cards WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM photos WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }
}
