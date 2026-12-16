package com.christmastogether.be.controller;

import com.christmastogether.be.common.ApiResponse;
import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.ornament.OrnamentDeleteResponse;
import com.christmastogether.be.dto.ornament.OrnamentMutationResponse;
import com.christmastogether.be.dto.ornament.OrnamentRequest;
import com.christmastogether.be.dto.tree.OrnamentSummaryDto;
import com.christmastogether.be.security.UserPrincipal;
import com.christmastogether.be.service.OrnamentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ornaments")
@Tag(name = "Ornaments", description = "Quản lý quả châu trang trí trên cây thông chung MAIN_TREE")
public class OrnamentController {

    private final OrnamentService ornamentService;

    public OrnamentController(OrnamentService ornamentService) {
        this.ornamentService = ornamentService;
    }

    @PostMapping
    @Operation(summary = "Đặt quả châu mới lên cây thông chung")
    public ResponseEntity<ApiResponse<OrnamentMutationResponse>> createOrnament(
            @Valid @RequestBody OrnamentRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        OrnamentMutationResponse response = ornamentService.createOrnament(request, principal.getId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo quả châu thành công", response));
    }

    @GetMapping
    @Operation(summary = "Lấy danh sách quả châu có phân trang")
    public ResponseEntity<ApiResponse<PageResponse<OrnamentSummaryDto>>> listOrnaments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        PageResponse<OrnamentSummaryDto> response = ornamentService.listOrnaments(page, size);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Chỉnh sửa quả châu của chính mình")
    public ResponseEntity<ApiResponse<OrnamentMutationResponse>> updateOrnament(
            @PathVariable Long id,
            @Valid @RequestBody OrnamentRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        OrnamentMutationResponse response = ornamentService.updateOrnament(id, request, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật quả châu thành công", response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Xóa quả châu của chính mình")
    public ResponseEntity<ApiResponse<OrnamentDeleteResponse>> deleteOrnament(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        OrnamentDeleteResponse response = ornamentService.deleteOrnament(id, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Xóa quả châu thành công", response));
    }
}
