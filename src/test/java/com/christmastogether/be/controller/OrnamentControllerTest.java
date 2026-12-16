package com.christmastogether.be.controller;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.ornament.OrnamentDeleteResponse;
import com.christmastogether.be.dto.ornament.OrnamentMutationResponse;
import com.christmastogether.be.dto.ornament.OrnamentRequest;
import com.christmastogether.be.dto.tree.CoordinatesDto;
import com.christmastogether.be.dto.tree.OrnamentSummaryDto;
import com.christmastogether.be.dto.tree.TreeOwnerDto;
import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.MaterialType;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.security.JwtService;
import com.christmastogether.be.security.SecurityConfig;
import com.christmastogether.be.service.OrnamentService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrnamentController.class)
@Import({SecurityConfig.class, JwtService.class})
class OrnamentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private OrnamentService ornamentService;

    @Test
    void ornamentEndpointsShouldRejectUnauthorizedRequests() throws Exception {
        mockMvc.perform(get("/api/v1/ornaments"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(post("/api/v1/ornaments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(put("/api/v1/ornaments/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(delete("/api/v1/ornaments/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void createOrnamentShouldReturn201WithoutSensitiveFields() throws Exception {
        OrnamentSummaryDto dto = sampleSummary(101L, "Thanh");
        when(ornamentService.createOrnament(any(OrnamentRequest.class), eq(1L)))
                .thenReturn(new OrnamentMutationResponse(dto, 5L));

        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(post("/api/v1/ornaments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.syncVersion").value(5))
                .andExpect(jsonPath("$.data.ornament.id").value(101))
                .andExpect(jsonPath("$.data.ornament.owner.displayName").value("Thanh"))
                .andExpect(jsonPath("$.data.ornament.owner.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.ornament.owner.email").doesNotExist());
    }

    @Test
    void createOrnamentShouldReturn400WhenPayloadInvalid() throws Exception {
        OrnamentRequest invalid = new OrnamentRequest(
                null, null, "not-hex", null, null,
                null, null,
                null, 1.0, 1.0,
                0.0, 0.0, 1.0
        );
        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(post("/api/v1/ornaments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
    }

    @Test
    void listOrnamentsShouldReturnPagedResponse() throws Exception {
        PageResponse<OrnamentSummaryDto> page = new PageResponse<>(
                List.of(sampleSummary(101L, "Thanh")),
                0, 20, 1L, 1, false
        );
        when(ornamentService.listOrnaments(0, 20)).thenReturn(page);
        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(get("/api/v1/ornaments?page=0&size=20")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].id").value(101))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    void updateOrnamentShouldHandleSuccessForbiddenAndNotFound() throws Exception {
        String token = createAccessToken(1L, "user@example.com");
        when(ornamentService.updateOrnament(eq(101L), any(OrnamentRequest.class), eq(1L)))
                .thenReturn(new OrnamentMutationResponse(sampleSummary(101L, "Thanh"), 6L));
        when(ornamentService.updateOrnament(eq(102L), any(OrnamentRequest.class), eq(1L)))
                .thenThrow(new BusinessException(ErrorCode.FORBIDDEN));
        when(ornamentService.updateOrnament(eq(999L), any(OrnamentRequest.class), eq(1L)))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy quả châu"));

        mockMvc.perform(put("/api/v1/ornaments/101")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.syncVersion").value(6));

        mockMvc.perform(put("/api/v1/ornaments/102")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(put("/api/v1/ornaments/999")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
    }

    @Test
    void deleteOrnamentShouldHandleSuccessForbiddenAndNotFound() throws Exception {
        String token = createAccessToken(1L, "user@example.com");
        when(ornamentService.deleteOrnament(101L, 1L))
                .thenReturn(new OrnamentDeleteResponse(101L, 7L));
        when(ornamentService.deleteOrnament(102L, 1L))
                .thenThrow(new BusinessException(ErrorCode.FORBIDDEN));
        when(ornamentService.deleteOrnament(999L, 1L))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy quả châu"));

        mockMvc.perform(delete("/api/v1/ornaments/101")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedId").value(101))
                .andExpect(jsonPath("$.data.syncVersion").value(7));

        mockMvc.perform(delete("/api/v1/ornaments/102")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(delete("/api/v1/ornaments/999")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
    }

    @Test
    void invalidJsonEnumAndTypeMismatchShouldReturn400WithoutLeakingInternals() throws Exception {
        String token = createAccessToken(1L, "user@example.com");

        // Malformed JSON
        mockMvc.perform(post("/api/v1/ornaments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        // Invalid enum value
        String invalidEnumJson = """
                {
                  "designMode": "INVALID_MODE",
                  "primaryColor": "#b91c1c",
                  "materialType": "GLASS",
                  "positionX": 0.5,
                  "positionY": 2.0,
                  "positionZ": 0.5,
                  "normalX": 0.0,
                  "normalY": 0.0,
                  "normalZ": 1.0
                }
                """;
        mockMvc.perform(post("/api/v1/ornaments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidEnumJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        // page=abc
        mockMvc.perform(get("/api/v1/ornaments?page=abc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        // invalid size -> service throws BAD_REQUEST
        when(ornamentService.listOrnaments(0, 101))
                .thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "Tham số phân trang không hợp lệ"));
        mockMvc.perform(get("/api/v1/ornaments?page=0&size=101")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        // non-numeric path variable ID
        mockMvc.perform(put("/api/v1/ornaments/abc")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        mockMvc.perform(delete("/api/v1/ornaments/abc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
    }

    private OrnamentRequest validRequest() {
        return new OrnamentRequest(
                DesignMode.PRESET, "CLASSIC_RED", "#b91c1c", "#d4af37", null,
                MaterialType.GLASS, "Merry Xmas",
                0.5, 2.0, 0.7,
                0.0, 0.0, 1.0
        );
    }

    private OrnamentSummaryDto sampleSummary(Long id, String ownerName) {
        return new OrnamentSummaryDto(
                id, DesignMode.PRESET, "CLASSIC_RED", "#b91c1c", "#d4af37", null,
                MaterialType.GLASS, "Merry Xmas",
                new CoordinatesDto(0.5, 2.0, 0.7, 0.0, 0.0, 1.0),
                new TreeOwnerDto(1L, ownerName),
                Instant.now()
        );
    }

    private String createAccessToken(Long userId, String email) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        user.setEmail(email);
        user.setRole(UserRole.USER);
        return jwtService.generateAccessToken(user);
    }
}
