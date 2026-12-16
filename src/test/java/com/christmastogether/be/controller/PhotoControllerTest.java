package com.christmastogether.be.controller;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.photo.PhotoDeleteResponse;
import com.christmastogether.be.dto.photo.PhotoDto;
import com.christmastogether.be.dto.photo.PhotoMutationResponse;
import com.christmastogether.be.dto.tree.GarlandPhotoDto;
import com.christmastogether.be.dto.tree.TreeOwnerDto;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.security.JwtService;
import com.christmastogether.be.security.SecurityConfig;
import com.christmastogether.be.service.PhotoService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PhotoController.class)
@Import({SecurityConfig.class, JwtService.class})
class PhotoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private PhotoService photoService;

    @Test
    void photoEndpointsShouldRejectUnauthorizedRequests() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3});
        mockMvc.perform(multipart("/api/v1/photos").file(file).param("usageType", "GARLAND"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/photos/garland"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/photos/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(delete("/api/v1/photos/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void uploadPhotoShouldReturn201WithoutSensitiveFields() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3});
        PhotoDto dto = new PhotoDto(
                10L, PhotoUsageType.GARLAND, "https://cdn.example.com/a.png", "Kỷ niệm",
                "image/png", 1024L, 100, 100, 1, new TreeOwnerDto(1L, "Thanh"), Instant.now()
        );
        when(photoService.uploadPhoto(any(), eq(PhotoUsageType.GARLAND), eq("Kỷ niệm"), eq(1), eq(1L)))
                .thenReturn(new PhotoMutationResponse(dto, 5L));

        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(multipart("/api/v1/photos")
                        .file(file)
                        .param("usageType", "GARLAND")
                        .param("caption", "Kỷ niệm")
                        .param("displayOrder", "1")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.syncVersion").value(5))
                .andExpect(jsonPath("$.data.photo.id").value(10))
                .andExpect(jsonPath("$.data.photo.storageKey").doesNotExist())
                .andExpect(jsonPath("$.data.photo.owner.email").doesNotExist())
                .andExpect(jsonPath("$.data.photo.owner.passwordHash").doesNotExist());
    }

    @Test
    void uploadPhotoShouldHandleValidationAndR2Errors() throws Exception {
        String token = createAccessToken(1L, "user@example.com");
        MockMultipartFile file = new MockMultipartFile("file", "bad.svg", "image/svg+xml", new byte[] {1, 2});

        when(photoService.uploadPhoto(any(), eq(PhotoUsageType.GARLAND), any(), any(), eq(1L)))
                .thenThrow(new BusinessException(ErrorCode.VALIDATION_ERROR, "Định dạng không hỗ trợ"));

        mockMvc.perform(multipart("/api/v1/photos")
                        .file(file)
                        .param("usageType", "GARLAND")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        when(photoService.uploadPhoto(any(), eq(PhotoUsageType.GARLAND), any(), any(), eq(1L)))
                .thenThrow(new BusinessException(ErrorCode.STORAGE_ERROR));

        mockMvc.perform(multipart("/api/v1/photos")
                        .file(file)
                        .param("usageType", "GARLAND")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.errorCode").value("STORAGE_ERROR"));
    }

    @Test
    void listGarlandAndMyPhotosShouldReturnPagedResponses() throws Exception {
        String token = createAccessToken(1L, "user@example.com");
        GarlandPhotoDto garlandDto = new GarlandPhotoDto(
                10L, "https://cdn.example.com/g.webp", "Memory", 800, 600, 1,
                new TreeOwnerDto(1L, "Thanh"), Instant.now()
        );
        PhotoDto myDto = new PhotoDto(
                20L, PhotoUsageType.CARD_ATTACHMENT, "https://cdn.example.com/c.webp", null,
                "image/webp", 2048L, 400, 300, null, new TreeOwnerDto(1L, "Thanh"), Instant.now()
        );

        when(photoService.listGarlandPhotos(0, 20))
                .thenReturn(new PageResponse<>(List.of(garlandDto), 0, 20, 1L, 1, false));
        when(photoService.listMyPhotos(1L, PhotoUsageType.CARD_ATTACHMENT, 0, 20))
                .thenReturn(new PageResponse<>(List.of(myDto), 0, 20, 1L, 1, false));

        mockMvc.perform(get("/api/v1/photos/garland?page=0&size=20")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(10))
                .andExpect(jsonPath("$.data.items[0].storageKey").doesNotExist());

        mockMvc.perform(get("/api/v1/photos/me?page=0&size=20&usageType=CARD_ATTACHMENT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(20))
                .andExpect(jsonPath("$.data.items[0].usageType").value("CARD_ATTACHMENT"));
    }

    @Test
    void deletePhotoShouldHandleSuccessForbiddenNotFoundAndBadId() throws Exception {
        String token = createAccessToken(1L, "user@example.com");
        when(photoService.deletePhoto(10L, 1L)).thenReturn(new PhotoDeleteResponse(10L, 8L));
        when(photoService.deletePhoto(20L, 1L)).thenThrow(new BusinessException(ErrorCode.FORBIDDEN));
        when(photoService.deletePhoto(999L, 1L)).thenThrow(new BusinessException(ErrorCode.NOT_FOUND));

        mockMvc.perform(delete("/api/v1/photos/10")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedId").value(10))
                .andExpect(jsonPath("$.data.syncVersion").value(8));

        mockMvc.perform(delete("/api/v1/photos/20")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(delete("/api/v1/photos/999")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        mockMvc.perform(delete("/api/v1/photos/abc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
    }

    private String createAccessToken(Long userId, String email) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        user.setEmail(email);
        user.setRole(UserRole.USER);
        return jwtService.generateAccessToken(user);
    }
}
