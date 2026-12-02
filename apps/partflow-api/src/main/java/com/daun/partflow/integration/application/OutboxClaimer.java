package com.daun.partflow.integration.application;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Relay 1단계: 보낼 행을 집는다(FR-ERP-01). 짧은 트랜잭션 하나다.
 *
 * <p>FOR UPDATE SKIP LOCKED로 집어 SENDING으로 바꾸고 locked_until을 적은 뒤 바로 커밋한다.
 * HTTP 전송은 이 트랜잭션 밖에서 한다(느린 외부 호출 동안 DB 잠금을 잡고 있지 않기 위해).
 */
@Component
public class OutboxClaimer {

    /** 집은 행. 전송에 필요한 값만 담는다. */
    public record Claimed(Long id, String eventType, String idempotencyKey, String payloadJson) {
    }

    private final JdbcTemplate jdbc;
    private final ErpProperties properties;
    private final Clock systemClock;

    public OutboxClaimer(JdbcTemplate jdbc, ErpProperties properties, Clock systemClock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.systemClock = systemClock;
    }

    /**
     * 대상: 보낼 때가 된 PENDING·RETRY, 그리고 SENDING인 채 locked_until이 지난 행
     * (전송 중에 앱이 죽었거나 결과 기록에 실패한 행. 다시 보내도 멱등키가 중복을 막는다).
     */
    @Transactional
    public List<Claimed> claim() {
        LocalDateTime now = LocalDateTime.now(systemClock);
        List<Claimed> claimed = jdbc.query("""
                SELECT id, event_type, idempotency_key, CAST(payload AS CHAR) AS payload
                FROM interface_outbox
                WHERE (status IN ('PENDING', 'RETRY') AND next_retry_at <= ?)
                   OR (status = 'SENDING' AND locked_until < ?)
                ORDER BY id
                LIMIT ?
                FOR UPDATE SKIP LOCKED
                """,
                (rs, rowNum) -> new Claimed(rs.getLong("id"), rs.getString("event_type"),
                        rs.getString("idempotency_key"), rs.getString("payload")),
                now, now, properties.relay().batchSize());
        if (claimed.isEmpty()) {
            return claimed;
        }
        LocalDateTime lockedUntil = now.plusSeconds(properties.relay().lockSeconds());
        jdbc.batchUpdate("UPDATE interface_outbox SET status = 'SENDING', locked_until = ? WHERE id = ?",
                claimed.stream().map(c -> new Object[] {lockedUntil, c.id()}).toList());
        return claimed;
    }
}
