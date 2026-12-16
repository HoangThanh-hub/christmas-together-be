package com.christmastogether.be.event;

import com.christmastogether.be.dto.websocket.TreeRealtimeEvent;
import com.christmastogether.be.dto.websocket.TreeRealtimeEventType;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TreeRealtimeEventListenerTest {

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @InjectMocks
    private TreeRealtimeEventListener listener;

    @Test
    void onTreeUpdatedShouldBroadcastRealtimePayloadOnce() {
        Instant now = Instant.now();
        TreeUpdatedEvent event = new TreeUpdatedEvent("MAIN_TREE", 15L, "ORNAMENT_CREATED", now);

        listener.onTreeUpdated(event);

        ArgumentCaptor<TreeRealtimeEvent> payloadCaptor = ArgumentCaptor.forClass(TreeRealtimeEvent.class);
        verify(messagingTemplate, times(1)).convertAndSend(eq("/topic/tree"), payloadCaptor.capture());

        TreeRealtimeEvent payload = payloadCaptor.getValue();
        assertNotNull(payload.eventId());
        assertEquals(TreeRealtimeEventType.ORNAMENT_CREATED, payload.eventType());
        assertEquals(15L, payload.syncVersion());
        assertEquals(now, payload.occurredAt());
    }

    @Test
    void onTreeUpdatedShouldIgnoreUnknownChangeType() {
        TreeUpdatedEvent event = new TreeUpdatedEvent("MAIN_TREE", 16L, "UNKNOWN_EVENT", Instant.now());

        listener.onTreeUpdated(event);

        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }
}
