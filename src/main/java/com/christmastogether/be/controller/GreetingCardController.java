package com.christmastogether.be.controller;

import com.christmastogether.be.common.ApiResponse;
import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.card.CardDeleteResponse;
import com.christmastogether.be.dto.card.CardDetailDto;
import com.christmastogether.be.dto.card.CardMutationResponse;
import com.christmastogether.be.dto.card.CardRequest;
import com.christmastogether.be.dto.tree.CardSummaryDto;
import com.christmastogether.be.security.UserPrincipal;
import com.christmastogether.be.service.GreetingCardService;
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
@RequestMapping("/api/v1/cards")
@Tag(name = "Greeting Cards", description = "Quản lý thiệp chúc mừng Giáng sinh trên cây thông chung MAIN_TREE")
public class GreetingCardController {

    private final GreetingCardService greetingCardService;

    public GreetingCardController(GreetingCardService greetingCardService) {
        this.greetingCardService = greetingCardService;
    }

    @PostMapping
    @Operation(summary = "Tạo thiệp chúc mừng mới trên cây thông chung")
    public ResponseEntity<ApiResponse<CardMutationResponse>> createCard(
            @Valid @RequestBody CardRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        CardMutationResponse response = greetingCardService.createCard(request, principal.getId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo thiệp thành công", response));
    }

    @GetMapping
    @Operation(summary = "Lấy danh sách thiệp chúc mừng có phân trang")
    public ResponseEntity<ApiResponse<PageResponse<CardSummaryDto>>> listCards(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        PageResponse<CardSummaryDto> response = greetingCardService.listCards(page, size);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết một thiệp chúc mừng")
    public ResponseEntity<ApiResponse<CardDetailDto>> getCardDetail(@PathVariable Long id) {
        CardDetailDto response = greetingCardService.getCardDetail(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Chỉnh sửa thiệp chúc mừng của chính mình")
    public ResponseEntity<ApiResponse<CardMutationResponse>> updateCard(
            @PathVariable Long id,
            @Valid @RequestBody CardRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        CardMutationResponse response = greetingCardService.updateCard(id, request, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật thiệp thành công", response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Xóa thiệp chúc mừng của chính mình")
    public ResponseEntity<ApiResponse<CardDeleteResponse>> deleteCard(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        CardDeleteResponse response = greetingCardService.deleteCard(id, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Xóa thiệp thành công", response));
    }
}
