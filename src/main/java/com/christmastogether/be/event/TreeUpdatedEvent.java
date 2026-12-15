package com.christmastogether.be.event;

import java.time.Instant;

/**
 * Sự kiện nội bộ khi trạng thái cây thông chung thay đổi.
 * Dùng để phát sự kiện WebSocket sau khi transaction commit thành công (AFTER_COMMIT) ở giai đoạn sau.
 */
public record TreeUpdatedEvent(
        String treeCode,
        Long syncVersion,
        String changeType,
        Instant occurredAt
) {
}
