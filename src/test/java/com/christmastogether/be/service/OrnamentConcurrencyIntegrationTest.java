package com.christmastogether.be.service;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.ornament.OrnamentMutationResponse;
import com.christmastogether.be.dto.ornament.OrnamentRequest;
import com.christmastogether.be.dto.tree.OrnamentSummaryDto;
import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.MaterialType;
import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.repository.OrnamentRepository;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration test chạy trên MySQL thật (chỉ kích hoạt khi có TEST_DB_URL trỏ tới database test riêng).
 * Kiểm chứng:
 * 1. Nhiều transaction tạo Ornament đồng thời không gây deadlock và tăng sync_version chính xác.
 * 2. Nếu INSERT thất bại, việc tăng sync_version bị rollback hoàn toàn.
 * 3. Phân trang ổn định theo createdAt DESC, id DESC khi nhiều bản ghi có cùng createdAt.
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
class OrnamentConcurrencyIntegrationTest {

    @Autowired
    private OrnamentService ornamentService;

    @Autowired
    private TreeService treeService;

    @Autowired
    private SharedTreeRepository sharedTreeRepository;

    @Autowired
    private OrnamentRepository ornamentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void concurrentCreateOrnamentsShouldNotDeadlockAndShouldIncrementSyncVersionExactly() throws Exception {
        SharedTree tree = treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            long initialSyncVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();
            long initialCount = ornamentRepository.countByTreeId(tree.getId());

            int threads = 12;
            CountDownLatch readyLatch = new CountDownLatch(threads);
            CountDownLatch startLatch = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(threads);

            try {
                List<Future<OrnamentMutationResponse>> futures = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    final int idx = i;
                    Callable<OrnamentMutationResponse> task = () -> {
                        readyLatch.countDown();
                        startLatch.await();
                        OrnamentRequest req = new OrnamentRequest(
                                DesignMode.CUSTOM,
                                null,
                                "#b91c1c",
                                "#d4af37",
                                "STRIPE",
                                MaterialType.GLASS,
                                "Concurrent #" + idx,
                                -1.0 + (idx * 0.15),
                                1.5 + (idx * 0.1),
                                0.5,
                                0.0,
                                0.0,
                                1.0
                        );
                        return ornamentService.createOrnament(req, testUser.getId());
                    };
                    futures.add(executor.submit(task));
                }

                readyLatch.await();
                startLatch.countDown();

                Set<Long> returnedVersions = new HashSet<>();
                for (Future<OrnamentMutationResponse> future : futures) {
                    OrnamentMutationResponse response = future.get();
                    returnedVersions.add(response.syncVersion());
                }

                assertEquals(threads, returnedVersions.size());

                long finalSyncVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                        .orElseThrow().getSyncVersion();
                long finalCount = ornamentRepository.countByTreeId(tree.getId());

                assertEquals(initialSyncVersion + threads, finalSyncVersion);
                assertEquals(initialCount + threads, finalCount);
                for (long v = initialSyncVersion + 1; v <= initialSyncVersion + threads; v++) {
                    assertTrue(returnedVersions.contains(v), "Thiếu syncVersion " + v);
                }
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

            // primaryColor vượt quá VARCHAR(20) trong MySQL -> save() ném DataAccessException sau khi incrementSyncVersion
            OrnamentRequest oversizedColorRequest = new OrnamentRequest(
                    DesignMode.CUSTOM,
                    null,
                    "#1234567890123456789012345",
                    null,
                    null,
                    MaterialType.GLASS,
                    "Should rollback",
                    0.5, 2.0, 0.5,
                    0.0, 0.0, 1.0
            );

            assertThrows(DataAccessException.class, () ->
                    ornamentService.createOrnament(oversizedColorRequest, testUser.getId()));

            long afterVersion = sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                    .orElseThrow().getSyncVersion();
            assertEquals(beforeVersion, afterVersion);
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void paginationShouldRemainStableWhenMultipleOrnamentsShareSameCreatedAt() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            List<Long> createdIds = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                OrnamentRequest req = new OrnamentRequest(
                        DesignMode.CUSTOM, null, "#b91c1c", null, null,
                        MaterialType.GLASS, "Same time #" + i,
                        0.2 * i, 2.0, 0.5,
                        0.0, 0.0, 1.0
                );
                createdIds.add(ornamentService.createOrnament(req, testUser.getId()).ornament().id());
            }

            // Ép cả 5 bản ghi có cùng created_at để kiểm tra tiêu chí sắp xếp phụ id DESC
            Timestamp fixedTime = Timestamp.from(Instant.parse("2030-01-01T00:00:00Z"));
            jdbcTemplate.update(
                    "UPDATE ornaments SET created_at = ? WHERE user_id = ?",
                    fixedTime, testUser.getId()
            );

            PageResponse<OrnamentSummaryDto> page0 = ornamentService.listOrnaments(0, 2);
            PageResponse<OrnamentSummaryDto> page1 = ornamentService.listOrnaments(1, 2);
            PageResponse<OrnamentSummaryDto> page2 = ornamentService.listOrnaments(2, 2);

            List<Long> pagedIds = new ArrayList<>();
            page0.items().forEach(item -> pagedIds.add(item.id()));
            page1.items().forEach(item -> pagedIds.add(item.id()));
            page2.items().stream().limit(1).forEach(item -> pagedIds.add(item.id()));

            // 5 bản ghi cùng created_at tương lai phải đứng đầu theo thứ tự id giảm dần: createdIds[4..0]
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
        user.setEmail("ornament-test-" + UUID.randomUUID() + "@test.local");
        user.setDisplayName("Ornament Test User");
        user.setRole(UserRole.USER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        return userRepository.saveAndFlush(user);
    }

    private void cleanupTestUserData(Long userId) {
        jdbcTemplate.update("DELETE FROM ornaments WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }
}
