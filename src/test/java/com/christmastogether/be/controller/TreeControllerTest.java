package com.christmastogether.be.controller;

import com.christmastogether.be.dto.tree.CoordinatesDto;
import com.christmastogether.be.dto.tree.GarlandPhotoDto;
import com.christmastogether.be.dto.tree.OrnamentSummaryDto;
import com.christmastogether.be.dto.tree.TreeInfoDto;
import com.christmastogether.be.dto.tree.TreeOwnerDto;
import com.christmastogether.be.dto.tree.TreeResponse;
import com.christmastogether.be.dto.tree.TreeSyncStatusResponse;
import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.MaterialType;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.security.JwtService;
import com.christmastogether.be.security.SecurityConfig;
import com.christmastogether.be.service.TreeService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TreeController.class)
@Import({SecurityConfig.class, JwtService.class})
class TreeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private TreeService treeService;

    @Test
    void treeEndpointsShouldRejectUnauthorizedRequests() throws Exception {
        mockMvc.perform(get("/api/v1/tree"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/tree/sync-status"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));
    }

    @Test
    void getTreeShouldReturnTreeDataWithoutSensitiveFields() throws Exception {
        OrnamentSummaryDto ornament = new OrnamentSummaryDto(
                10L, DesignMode.PRESET, "CLASSIC_RED", "#b91c1c", null, null,
                MaterialType.GLASS, "Merry Xmas",
                new CoordinatesDto(0.5, 2.0, 0.7, 0.0, 0.0, 1.0),
                new TreeOwnerDto(1L, "Thanh"),
                Instant.now()
        );
        GarlandPhotoDto photo = new GarlandPhotoDto(
                20L, "https://cdn.example.com/p.webp", "Memory", 800, 600, 1,
                new TreeOwnerDto(1L, "Thanh"),
                Instant.now()
        );
        TreeResponse response = new TreeResponse(
                new TreeInfoDto(1L, "MAIN_TREE", "Christmas Together Community Tree", "Desc", 7L),
                List.of(ornament), false,
                List.of(), false,
                List.of(photo), false
        );
        when(treeService.getTree()).thenReturn(response);

        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(get("/api/v1/tree")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tree.code").value("MAIN_TREE"))
                .andExpect(jsonPath("$.data.tree.syncVersion").value(7))
                .andExpect(jsonPath("$.data.ornaments[0].owner.displayName").value("Thanh"))
                .andExpect(jsonPath("$.data.ornaments[0].owner.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.ornaments[0].owner.email").doesNotExist())
                .andExpect(jsonPath("$.data.garlandPhotos[0].storageKey").doesNotExist());
    }

    @Test
    void getTreeShouldReturn404WhenMainTreeMissing() throws Exception {
        when(treeService.getTree()).thenThrow(new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy cây thông chung"));

        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(get("/api/v1/tree")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
    }

    @Test
    void getSyncStatusShouldReturnCodeAndVersion() throws Exception {
        when(treeService.getSyncStatus()).thenReturn(
                new TreeSyncStatusResponse("MAIN_TREE", 15L, Instant.now())
        );

        String token = createAccessToken(1L, "user@example.com");

        mockMvc.perform(get("/api/v1/tree/sync-status")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.code").value("MAIN_TREE"))
                .andExpect(jsonPath("$.data.syncVersion").value(15))
                .andExpect(jsonPath("$.data.serverTimestamp").exists());
    }

    private String createAccessToken(Long userId, String email) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        user.setEmail(email);
        user.setRole(UserRole.USER);
        return jwtService.generateAccessToken(user);
    }
}
