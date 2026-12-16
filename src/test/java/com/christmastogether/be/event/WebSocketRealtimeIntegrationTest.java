package com.christmastogether.be.event;

import com.christmastogether.be.dto.card.CardRequest;
import com.christmastogether.be.dto.ornament.OrnamentRequest;
import com.christmastogether.be.dto.websocket.TreeRealtimeEvent;
import com.christmastogether.be.dto.websocket.TreeRealtimeEventType;
import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.MaterialType;
import com.christmastogether.be.entity.PhotoUsageType;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.repository.UserRepository;
import com.christmastogether.be.service.GreetingCardService;
import com.christmastogether.be.service.OrnamentService;
import com.christmastogether.be.service.PhotoService;
import com.christmastogether.be.service.TreeService;
import com.christmastogether.be.service.storage.ObjectStorageService;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Integration test chạy trên MySQL thật (TEST_DB_URL) để kiểm chứng:
 * - Tất cả 8 loại sự kiện từ Ornament, Card, Photo CRUD được broadcast AFTER_COMMIT đúng 1 lần.
 * - Upload CARD_ATTACHMENT không broadcast event.
 * - Xóa CARD_ATTACHMENT đang gắn Card broadcast CARD_UPDATED.
 * - Transaction rollback không broadcast event.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
@TestPropertySource(properties = {
        "spring.datasource.url=${TEST_DB_URL}",
        "spring.datasource.username=${TEST_DB_USERNAME}",
        "spring.datasource.password=${TEST_DB_PASSWORD}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class WebSocketRealtimeIntegrationTest {

    @Autowired
    private OrnamentService ornamentService;

    @Autowired
    private GreetingCardService greetingCardService;

    @Autowired
    private PhotoService photoService;

    @Autowired
    private TreeService treeService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private SimpMessagingTemplate messagingTemplate;

    @MockitoBean
    private ObjectStorageService objectStorageService;

    private byte[] validPngBytes;

    @BeforeEach
    void setUp() throws Exception {
        reset(messagingTemplate);
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 10, 10);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        validPngBytes = out.toByteArray();

        when(objectStorageService.uploadObject(anyString(), any(), anyString()))
                .thenAnswer(inv -> "https://cdn.example.com/" + inv.getArgument(0, String.class));
    }

    @Test
    void allMutationsShouldBroadcastExpectedRealtimeEventsAfterCommit() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            // 1. Ornament CRUD
            var ornCreated = ornamentService.createOrnament(ornamentReq("Init"), testUser.getId());
            ornamentService.updateOrnament(ornCreated.ornament().id(), ornamentReq("Updated"), testUser.getId());
            ornamentService.deleteOrnament(ornCreated.ornament().id(), testUser.getId());

            // 2. Card CRUD
            var cardCreated = greetingCardService.createCard(cardReq(null), testUser.getId());
            greetingCardService.updateCard(cardCreated.card().id(), cardReq(null), testUser.getId());
            greetingCardService.deleteCard(cardCreated.card().id(), testUser.getId());

            // 3. Garland Photo CRUD
            MockMultipartFile garlandFile = new MockMultipartFile("file", "g.png", "image/png", validPngBytes);
            var garlandCreated = photoService.uploadPhoto(garlandFile, PhotoUsageType.GARLAND, "Mem", 1, testUser.getId());
            photoService.deletePhoto(garlandCreated.photo().id(), testUser.getId());

            ArgumentCaptor<TreeRealtimeEvent> captor = ArgumentCaptor.forClass(TreeRealtimeEvent.class);
            verify(messagingTemplate, times(8)).convertAndSend(eq("/topic/tree"), captor.capture());

            List<TreeRealtimeEventType> types = captor.getAllValues().stream()
                    .map(TreeRealtimeEvent::eventType)
                    .toList();

            assertEquals(List.of(
                    TreeRealtimeEventType.ORNAMENT_CREATED,
                    TreeRealtimeEventType.ORNAMENT_UPDATED,
                    TreeRealtimeEventType.ORNAMENT_DELETED,
                    TreeRealtimeEventType.CARD_CREATED,
                    TreeRealtimeEventType.CARD_UPDATED,
                    TreeRealtimeEventType.CARD_DELETED,
                    TreeRealtimeEventType.PHOTO_CREATED,
                    TreeRealtimeEventType.PHOTO_DELETED
            ), types);
            captor.getAllValues().forEach(evt -> {
                assertNotNull(evt.eventId());
                assertNotNull(evt.syncVersion());
                assertNotNull(evt.occurredAt());
            });
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void cardAttachmentUploadShouldNotBroadcastAndDeletingAttachedPhotoShouldBroadcastCardUpdated() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            MockMultipartFile cardFile = new MockMultipartFile("file", "c.png", "image/png", validPngBytes);
            Long photoId = photoService.uploadPhoto(cardFile, PhotoUsageType.CARD_ATTACHMENT, null, null, testUser.getId())
                    .photo().id();
            verifyNoInteractions(messagingTemplate);

            greetingCardService.createCard(cardReq(photoId), testUser.getId());
            photoService.deletePhoto(photoId, testUser.getId());

            ArgumentCaptor<TreeRealtimeEvent> captor = ArgumentCaptor.forClass(TreeRealtimeEvent.class);
            verify(messagingTemplate, times(2)).convertAndSend(eq("/topic/tree"), captor.capture());
            assertEquals(TreeRealtimeEventType.CARD_CREATED, captor.getAllValues().get(0).eventType());
            assertEquals(TreeRealtimeEventType.CARD_UPDATED, captor.getAllValues().get(1).eventType());
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    @Test
    void rolledBackTransactionShouldNotBroadcastEvent() {
        treeService.ensureMainTreeExists();
        User testUser = createTestUser();

        try {
            OrnamentRequest oversizedColor = new OrnamentRequest(
                    DesignMode.CUSTOM, null, "#1234567890123456789012345", null, null,
                    MaterialType.GLASS, "Should rollback",
                    0.5, 2.0, 0.5, 0.0, 0.0, 1.0
            );

            assertThrows(DataAccessException.class, () ->
                    ornamentService.createOrnament(oversizedColor, testUser.getId()));

            verifyNoInteractions(messagingTemplate);
        } finally {
            cleanupTestUserData(testUser.getId());
        }
    }

    private OrnamentRequest ornamentReq(String msg) {
        return new OrnamentRequest(
                DesignMode.CUSTOM, null, "#b91c1c", "#d4af37", null,
                MaterialType.GLASS, msg,
                0.5, 2.0, 0.5, 0.0, 0.0, 1.0
        );
    }

    private CardRequest cardReq(Long photoId) {
        return new CardRequest(
                "CLASSIC_WARM", "Title", "Merry Christmas", "Tester", photoId,
                0.5, 2.0, 0.5, 0.0, 0.0, 1.0
        );
    }

    private User createTestUser() {
        User user = new User();
        user.setEmail("ws-test-" + UUID.randomUUID() + "@test.local");
        user.setDisplayName("WS Test User");
        user.setRole(UserRole.USER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        return userRepository.saveAndFlush(user);
    }

    private void cleanupTestUserData(Long userId) {
        jdbcTemplate.update("DELETE FROM greeting_cards WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM ornaments WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM photos WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }
}
