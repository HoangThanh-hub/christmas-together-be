package com.christmastogether.be.dto.websocket;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload sự kiện WebSocket gửi tới /topic/tree.
 * Không chứa dữ liệu nhạy cảm hay Entity trực tiếp.
 */
public record TreeRealtimeEvent(
        UUID eventId,
        TreeRealtimeEventType eventType,
        Long syncVersion,
        Instant occurredAt
) {

    public static TreeRealtimeEvent of(TreeRealtimeEventType eventType, Long syncVersion, Instant occurredAt) {
        return new TreeRealtimeEvent(
                UUID.randomUUID(),
                eventType,
                syncVersion,
                occurredAt
        );
    }
}
