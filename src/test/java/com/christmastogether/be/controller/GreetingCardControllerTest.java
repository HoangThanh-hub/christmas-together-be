package com.christmastogether.be.controller;

import com.christmastogether.be.common.PageResponse;
import com.christmastogether.be.dto.card.CardDeleteResponse;
import com.christmastogether.be.dto.card.CardDetailDto;
import com.christmastogether.be.dto.card.CardMutationResponse;
import com.christmastogether.be.dto.card.CardRequest;
import com.christmastogether.be.dto.tree.CardSummaryDto;
import com.christmastogether.be.dto.tree.CoordinatesDto;
import com.christmastogether.be.dto.tree.TreeOwnerDto;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.security.JwtService;
import com.christmastogether.be.security.SecurityConfig;
import com.christmastogether.be.service.GreetingCardService;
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

@WebMvcTest(GreetingCardController.class)
@Import({SecurityConfig.class, JwtService.class})
class GreetingCardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private GreetingCardService greetingCardService;

    @Test
    void cardEndpointsShouldRejectUnauthorizedRequests() throws Exception {
        mockMvc.perform(get("/api/v1/cards"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/cards/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(post("/api/v1/cards")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest(null))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(put("/api/v1/cards/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest(null))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(delete("/api/v1/cards/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void createCardShouldReturn201WithoutSensitiveFields() throws Exception {
        when(greetingCardService.createCard(any(CardRequest.class), eq(1L)))
                .thenReturn(new CardMutationResponse(sampleDetail(101L, 50L), 5L));

        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(post("/api/v1/cards")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest(50L))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.syncVersion").value(5))
                .andExpect(jsonPath("$.data.card.id").value(101))
                .andExpect(jsonPath("$.data.card.content").value("Chúc Giáng sinh an lành!"))
                .andExpect(jsonPath("$.data.card.owner.displayName").value("Thanh"))
                .andExpect(jsonPath("$.data.card.owner.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.card.owner.email").doesNotExist());
    }

    @Test
    void createCardShouldReturn400WhenInvalidAnd409WhenPhotoConflict() throws Exception {
        String token = createAccessToken(1L, "user@example.com");

        CardRequest invalid = new CardRequest("", null, "", null, null, null, 1.0, 1.0, 0.0, 0.0, 1.0);
        mockMvc.perform(post("/api/v1/cards")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        when(greetingCardService.createCard(any(CardRequest.class), eq(1L)))
                .thenThrow(new BusinessException(ErrorCode.CONFLICT, "Ảnh đã gắn cho thiệp khác"));
        mockMvc.perform(post("/api/v1/cards")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest(50L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CONFLICT"));
    }

    @Test
    void listAndGetDetailShouldReturnExpectedPayloads() throws Exception {
        String token = createAccessToken(1L, "user@example.com");
        PageResponse<CardSummaryDto> page = new PageResponse<>(
                List.of(sampleSummary(101L)), 0, 20, 1L, 1, false
        );
        when(greetingCardService.listCards(0, 20)).thenReturn(page);
        when(greetingCardService.getCardDetail(101L)).thenReturn(sampleDetail(101L, null));
        when(greetingCardService.getCardDetail(999L))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy thiệp"));

        mockMvc.perform(get("/api/v1/cards?page=0&size=20")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(101))
                .andExpect(jsonPath("$.data.items[0].content").doesNotExist());

        mockMvc.perform(get("/api/v1/cards/101")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(101))
                .andExpect(jsonPath("$.data.content").value("Chúc Giáng sinh an lành!"))
                .andExpect(jsonPath("$.data.updatedAt").exists());

        mockMvc.perform(get("/api/v1/cards/999")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
    }

    @Test
    void updateAndDeleteShouldHandleSuccessForbiddenAndNotFound() throws Exception {
        String token = createAccessToken(1L, "user@example.com");
        when(greetingCardService.updateCard(eq(101L), any(CardRequest.class), eq(1L)))
                .thenReturn(new CardMutationResponse(sampleDetail(101L, null), 6L));
        when(greetingCardService.updateCard(eq(102L), any(CardRequest.class), eq(1L)))
                .thenThrow(new BusinessException(ErrorCode.FORBIDDEN));
        when(greetingCardService.deleteCard(101L, 1L))
                .thenReturn(new CardDeleteResponse(101L, 7L));
        when(greetingCardService.deleteCard(999L, 1L))
                .thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy thiệp"));

        mockMvc.perform(put("/api/v1/cards/101")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest(null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.syncVersion").value(6));

        mockMvc.perform(put("/api/v1/cards/102")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest(null))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(delete("/api/v1/cards/101")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedId").value(101))
                .andExpect(jsonPath("$.data.syncVersion").value(7));

        mockMvc.perform(delete("/api/v1/cards/999")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
    }

    @Test
    void invalidJsonAndTypeMismatchShouldReturn400() throws Exception {
        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(post("/api/v1/cards")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        mockMvc.perform(get("/api/v1/cards?page=abc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        mockMvc.perform(get("/api/v1/cards/abc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
    }

    private CardRequest validRequest(Long photoId) {
        return new CardRequest(
                "CLASSIC_WARM",
                "Gửi bạn",
                "Chúc Giáng sinh an lành!",
                "Thanh",
                photoId,
                0.5, 2.0, 0.7,
                0.0, 0.0, 1.0
        );
    }

    private CardSummaryDto sampleSummary(Long id) {
        return new CardSummaryDto(
                id, "CLASSIC_WARM", "Gửi bạn", "Thanh", null, null,
                new CoordinatesDto(0.5, 2.0, 0.7, 0.0, 0.0, 1.0),
                new TreeOwnerDto(1L, "Thanh"),
                Instant.now()
        );
    }

    private CardDetailDto sampleDetail(Long id, Long photoId) {
        String photoUrl = photoId != null ? "https://cdn.example.com/" + photoId + ".webp" : null;
        return new CardDetailDto(
                id, "CLASSIC_WARM", "Gửi bạn", "Chúc Giáng sinh an lành!", "Thanh",
                photoId, photoUrl,
                new CoordinatesDto(0.5, 2.0, 0.7, 0.0, 0.0, 1.0),
                new TreeOwnerDto(1L, "Thanh"),
                Instant.now(), Instant.now()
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
