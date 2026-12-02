package com.daun.partflow.integration.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Outbox: 외부(ERP)로 보낼 전표를, 그 전표가 생긴 업무 데이터와 같은 트랜잭션으로 저장해 두는 전송 대기 행.
 * 업무가 커밋되면 반드시 전송 대기도 남고, 롤백되면 함께 사라진다. 실제 전송은 Relay가 따로 한다.
 *
 * <p>시각은 모두 실제 시각이다(가상 시각이 아니다).
 */
@Entity
@Table(name = "interface_outbox")
public class InterfaceOutbox {

    private static final int MAX_ERROR_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(name = "event_type", nullable = false)
    private OutboxEventType eventType;

    @Column(name = "aggregate_id", nullable = false)
    private Long aggregateId;

    /** 같은 전표를 두 번 보내도 ERP가 한 번만 처리하게 하는 키. {유형}-{id} */
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 60)
    private String idempotencyKey;

    @Column(nullable = false, columnDefinition = "json")
    private String payload;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private OutboxStatus status;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_retry_at", nullable = false)
    private LocalDateTime nextRetryAt;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    protected InterfaceOutbox() {
    }

    /** 새 전송 대기 행. 바로 보낼 수 있는 상태(PENDING, next_retry_at = 지금)로 만든다. */
    public static InterfaceOutbox pending(OutboxEventType eventType, Long aggregateId, String payloadJson,
            LocalDateTime now) {
        InterfaceOutbox outbox = new InterfaceOutbox();
        outbox.eventType = eventType;
        outbox.aggregateId = aggregateId;
        outbox.idempotencyKey = eventType.name() + "-" + aggregateId;
        outbox.payload = payloadJson;
        outbox.status = OutboxStatus.PENDING;
        outbox.retryCount = 0;
        outbox.nextRetryAt = now;
        outbox.createdAt = now;
        return outbox;
    }

    public boolean isSending() {
        return status == OutboxStatus.SENDING;
    }

    /** 전송 성공(2xx 또는 이미 받은 전표라는 409). SENDING → SENT */
    public void markSent(LocalDateTime now) {
        requireSending("전송 완료 처리");
        this.status = OutboxStatus.SENT;
        this.sentAt = now;
        this.lockedUntil = null;
        this.lastError = null;
    }

    /** 일시적 실패(5xx, 타임아웃, 연결 실패). SENDING → RETRY, 지정한 시각 뒤에 다시 보낸다. */
    public void scheduleRetry(int retryCount, LocalDateTime nextRetryAt, String error) {
        requireSending("재시도 예약");
        this.status = OutboxStatus.RETRY;
        this.retryCount = retryCount;
        this.nextRetryAt = nextRetryAt;
        this.lockedUntil = null;
        this.lastError = truncate(error);
    }

    /** 자동 재시도를 끝낸다. SENDING → FAILED. 이후에는 수동 재처리로만 다시 보낸다. */
    public void markFailed(int retryCount, String error) {
        requireSending("실패 처리");
        this.status = OutboxStatus.FAILED;
        this.retryCount = retryCount;
        this.lockedUntil = null;
        this.lastError = truncate(error);
    }

    /** 수동 재처리(FR-ERP-05). FAILED → RETRY, 횟수를 0으로 되돌리고 바로 보낼 수 있게 한다. */
    public void retryManually(LocalDateTime now) {
        if (status != OutboxStatus.FAILED) {
            throw new com.daun.partflow.common.error.BusinessException(
                    com.daun.partflow.common.error.ErrorCode.INVALID_STATE,
                    "Outbox " + id + "은(는) " + status + " 상태라 재처리할 수 없습니다(FAILED만 가능)");
        }
        this.status = OutboxStatus.RETRY;
        this.retryCount = 0;
        this.nextRetryAt = now;
    }

    private void requireSending(String action) {
        if (status != OutboxStatus.SENDING) {
            throw new IllegalStateException("Outbox " + id + "은(는) " + status + " 상태라 " + action + "할 수 없습니다");
        }
    }

    private static String truncate(String error) {
        return error == null || error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
    }

    public Long getId() {
        return id;
    }

    public OutboxEventType getEventType() {
        return eventType;
    }

    public Long getAggregateId() {
        return aggregateId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getPayload() {
        return payload;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    public String getLastError() {
        return lastError;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }
}
