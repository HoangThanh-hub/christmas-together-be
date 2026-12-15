package com.christmastogether.be.config;

import com.christmastogether.be.service.TreeService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Đảm bảo bản ghi cây thông cộng đồng MAIN_TREE luôn tồn tại khi ứng dụng khởi động.
 */
@Component
public class TreeInitializer implements ApplicationRunner {

    private final TreeService treeService;

    public TreeInitializer(TreeService treeService) {
        this.treeService = treeService;
    }

    @Override
    public void run(ApplicationArguments args) {
        treeService.ensureMainTreeExists();
    }
}
