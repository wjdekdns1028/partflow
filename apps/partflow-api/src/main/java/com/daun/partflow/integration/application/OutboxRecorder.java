package com.daun.partflow.integration.application;

import com.daun.partflow.integration.domain.ErpEvents;
import com.daun.partflow.integration.domain.InterfaceOutbox;
import com.daun.partflow.integration.domain.RetryPolicy;
import com.daun.partflow.integration.infra.ErpClient.Outcome;
import com.daun.partflow.integration.infra.ErpClient.SendResult;
import com.daun.partflow.integration.infra.OutboxRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Relay 3단계: 전송 결과를 기록한다(FR-ERP-02·03·04). 건마다 짧은 트랜잭션 하나다.
 * <ul>
 *   <li>2xx, 409(이미 받은 전표) → SENT</li>
 *   <li>5xx, 타임아웃, 연결 실패 → retry_count를 올리고 RETRY, 한도에 닿으면 FAILED</li>
 *   <li>409 외의 4xx → 곧바로 FAILED</li>
 * </ul>
 * 시도마다 interface_log에 한 줄을 남긴다.
 */
@Component
public class OutboxRecorder {

    private static final Logger log = LoggerFactory.getLogger(OutboxRecorder.class);

    private final OutboxRepository outboxRepository;
    private final JdbcTemplate jdbc;
    private final RetryPolicy retryPolicy;
    private final ApplicationEventPublisher events;
    private final Clock systemClock;

    public OutboxRecorder(OutboxRepository outboxRepository, JdbcTemplate jdbc, ErpProperties properties,
            ApplicationEventPublisher events, Clock systemClock) {
        this.outboxRepository = outboxRepository;
        this.jdbc = jdbc;
        this.retryPolicy = properties.retryPolicy();
        this.events = events;
        this.systemClock = systemClock;
    }

    @Transactional
    public void record(Long outboxId, SendResult result) {
        InterfaceOutbox outbox = outboxRepository.findByIdForUpdate(outboxId).orElse(null);
        // 잠금 시간이 지나 다른 실행이 다시 집어 이미 결과를 적었을 수 있다. 그 결과를 덮어쓰지 않는다.
        if (outbox == null || !outbox.isSending()) {
            log.warn("Outbox {}은(는) SENDING이 아니어서 전송 결과를 기록하지 않습니다", outboxId);
            return;
        }
        LocalDateTime now = LocalDateTime.now(systemClock);
        jdbc.update("""
                INSERT INTO interface_log (outbox_id, http_status, error, duration_ms, requested_at)
                VALUES (?, ?, ?, ?, ?)
                """, outboxId, result.httpStatus(), result.error(), result.durationMs(),
                now.minusNanos(result.durationMs() * 1_000_000L));

        String type = outbox.getEventType().name();
        if (result.delivered()) {
            outbox.markSent(now);
            events.publishEvent(new ErpEvents.Sent(outboxId, type, outbox.getIdempotencyKey()));
        } else if (result.outcome() == Outcome.RETRYABLE) {
            RetryPolicy.Decision decision = retryPolicy.afterFailure(outbox.getRetryCount());
            if (decision.failed()) {
                outbox.markFailed(decision.retryCount(), result.error());
                events.publishEvent(new ErpEvents.Failed(outboxId, type, decision.retryCount(), result.error()));
            } else {
                outbox.scheduleRetry(decision.retryCount(), now.plus(decision.delay()), result.error());
            }
        } else {
            // 다시 보내도 같은 결과인 거절(4xx): 재시도 없이 끝낸다.
            outbox.markFailed(outbox.getRetryCount(), result.error());
            events.publishEvent(new ErpEvents.Failed(outboxId, type, outbox.getRetryCount(), result.error()));
        }
    }
}
