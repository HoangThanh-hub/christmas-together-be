package com.christmastogether.be.controller;

import com.christmastogether.be.common.ApiResponse;
import com.christmastogether.be.dto.tree.TreeResponse;
import com.christmastogether.be.dto.tree.TreeSyncStatusResponse;
import com.christmastogether.be.service.TreeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tree")
@Tag(name = "Shared Tree", description = "Lấy trạng thái cây thông Giáng sinh chung MAIN_TREE")
public class TreeController {

    private final TreeService treeService;

    public TreeController(TreeService treeService) {
        this.treeService = treeService;
    }

    @GetMapping
    @Operation(summary = "Lấy thông tin cây thông chung, ornaments, cards và garland photos")
    public ResponseEntity<ApiResponse<TreeResponse>> getTree() {
        return ResponseEntity.ok(ApiResponse.ok(treeService.getTree()));
    }

    @GetMapping("/sync-status")
    @Operation(summary = "Lấy syncVersion hiện tại của MAIN_TREE")
    public ResponseEntity<ApiResponse<TreeSyncStatusResponse>> getSyncStatus() {
        return ResponseEntity.ok(ApiResponse.ok(treeService.getSyncStatus()));
    }
}
