package com.christmastogether.be.service;

import com.christmastogether.be.entity.SharedTree;
import com.christmastogether.be.repository.SharedTreeRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Integration test chạy trực tiếp trên MySQL thật (chỉ kích hoạt khi có biến môi trường DB_URL).
 * Kiểm chứng tình huống nhiều luồng/instance khởi tạo MAIN_TREE đồng thời trên bảng trống.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_URL", matches = ".+")
@TestPropertySource(properties = {
        "spring.datasource.url=${DB_URL}",
        "spring.datasource.username=${DB_USERNAME}",
        "spring.datasource.password=${DB_PASSWORD}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class MainTreeConcurrencyIntegrationTest {

    @Autowired
    private TreeService treeService;

    @Autowired
    private SharedTreeRepository sharedTreeRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void concurrentEnsureMainTreeExistsShouldCreateSingleRecordAndSucceedAcrossAllThreads() throws Exception {
        // Xóa tạm MAIN_TREE để mô phỏng database trống trước khi 4 luồng khởi tạo đồng thời
        sharedTreeRepository.findByCode(TreeService.MAIN_TREE_CODE)
                .ifPresent(sharedTreeRepository::delete);

        int threads = 4;
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);

        try {
            List<Future<SharedTree>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<SharedTree> task = () -> {
                    readyLatch.countDown();
                    startLatch.await();
                    return treeService.ensureMainTreeExists();
                };
                futures.add(executor.submit(task));
            }

            readyLatch.await();
            startLatch.countDown();

            Long expectedId = null;
            for (Future<SharedTree> future : futures) {
                SharedTree result = future.get();
                assertNotNull(result);
                assertEquals(TreeService.MAIN_TREE_CODE, result.getCode());
                if (expectedId == null) {
                    expectedId = result.getId();
                } else {
                    assertEquals(expectedId, result.getId());
                }
            }

            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM shared_trees WHERE code = ?",
                    Integer.class,
                    TreeService.MAIN_TREE_CODE
            );
            assertEquals(1, count);
        } finally {
            executor.shutdownNow();
            treeService.ensureMainTreeExists();
        }
    }
}
