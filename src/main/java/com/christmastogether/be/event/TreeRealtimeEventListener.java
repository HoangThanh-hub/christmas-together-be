package com.christmastogether.be.event;

import com.christmastogether.be.dto.websocket.TreeRealtimeEvent;
import com.christmastogether.be.dto.websocket.TreeRealtimeEventType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lắng nghe TreeUpdatedEvent và chỉ broadcast qua WebSocket /topic/tree
 * sau khi transaction ghi dữ liệu vào database đã commit thành công (AFTER_COMMIT).
 */
@Component
public class TreeRealtimeEventListener {

    public static final String TREE_TOPIC = "/topic/tree";
    private static final Logger log = LoggerFactory.getLogger(TreeRealtimeEventListener.class);

    private final SimpMessagingTemplate messagingTemplate;

    public TreeRealtimeEventListener(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTreeUpdated(TreeUpdatedEvent event) {
        if (event == null || event.changeType() == null) {
            return;
        }

        TreeRealtimeEventType eventType;
        try {
            eventType = TreeRealtimeEventType.valueOf(event.changeType());
        } catch (IllegalArgumentException ex) {
            log.warn("Bỏ qua TreeUpdatedEvent với changeType không hợp lệ: {}", event.changeType());
            return;
        }

        TreeRealtimeEvent payload = TreeRealtimeEvent.of(
                eventType,
                event.syncVersion(),
                event.occurredAt()
        );
        messagingTemplate.convertAndSend(TREE_TOPIC, payload);
    }
}
