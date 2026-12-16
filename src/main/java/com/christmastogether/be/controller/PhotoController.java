package com.christmastogether.be.controller;

import com.christmastogether.be.common.ApiResponse;
import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.photo.PhotoDeleteResponse;
import com.christmastogether.be.dto.photo.PhotoDto;
import com.christmastogether.be.dto.photo.PhotoMutationResponse;
import com.christmastogether.be.dto.tree.GarlandPhotoDto;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.security.UserPrincipal;
import com.christmastogether.be.service.PhotoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/photos")
@Tag(name = "Photos", description = "Quản lý ảnh dây kỷ niệm GARLAND và ảnh đính kèm thiệp CARD_ATTACHMENT")
public class PhotoController {

    private final PhotoService photoService;

    public PhotoController(PhotoService photoService) {
        this.photoService = photoService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Tải ảnh mới lên Cloudflare R2 và lưu metadata")
    public ResponseEntity<ApiResponse<PhotoMutationResponse>> uploadPhoto(
            @RequestPart("file") MultipartFile file,
            @RequestParam("usageType") PhotoUsageType usageType,
            @RequestParam(value = "caption", required = false) String caption,
            @RequestParam(value = "displayOrder", required = false) Integer displayOrder,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        PhotoMutationResponse response = photoService.uploadPhoto(
                file, usageType, caption, displayOrder, principal.getId()
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tải ảnh lên thành công", response));
    }

    @GetMapping("/garland")
    @Operation(summary = "Lấy danh sách ảnh dây kỷ niệm GARLAND trên MAIN_TREE")
    public ResponseEntity<ApiResponse<PageResponse<GarlandPhotoDto>>> listGarlandPhotos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        PageResponse<GarlandPhotoDto> response = photoService.listGarlandPhotos(page, size);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @GetMapping("/me")
    @Operation(summary = "Lấy danh sách ảnh của người dùng hiện tại")
    public ResponseEntity<ApiResponse<PageResponse<PhotoDto>>> listMyPhotos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(value = "usageType", required = false) PhotoUsageType usageType,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        PageResponse<PhotoDto> response = photoService.listMyPhotos(principal.getId(), usageType, page, size);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Xóa ảnh của chính mình")
    public ResponseEntity<ApiResponse<PhotoDeleteResponse>> deletePhoto(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        PhotoDeleteResponse response = photoService.deletePhoto(id, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Xóa ảnh thành công", response));
    }
}
