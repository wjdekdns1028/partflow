package com.daun.partflow.integration.api;

import com.daun.partflow.integration.domain.InterfaceOutbox;
import java.time.LocalDateTime;

/** 시각은 모두 실제 시각이다. */
public record OutboxResponse(Long id, String eventType, Long aggregateId, String idempotencyKey, String status,
        int retryCount, LocalDateTime nextRetryAt, String lastError, LocalDateTime createdAt, LocalDateTime sentAt) {

    public static OutboxResponse of(InterfaceOutbox outbox) {
        return new OutboxResponse(outbox.getId(), outbox.getEventType().name(), outbox.getAggregateId(),
                outbox.getIdempotencyKey(), outbox.getStatus().name(), outbox.getRetryCount(),
                outbox.getNextRetryAt(), outbox.getLastError(), outbox.getCreatedAt(), outbox.getSentAt());
    }
}
