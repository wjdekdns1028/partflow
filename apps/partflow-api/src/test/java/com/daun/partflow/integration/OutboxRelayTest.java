package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.daun.partflow.integration.application.OutboxRecorder;
import com.daun.partflow.integration.application.OutboxRelay;
import com.daun.partflow.integration.domain.ErpEvents;
import com.daun.partflow.integration.infra.ErpClient.Outcome;
import com.daun.partflow.integration.infra.ErpClient.SendResult;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * FR-ERP-01~04: Relay, 전송, 재시도, 연계 로그. 실제 가상 ERP로 보낸다.
 *
 * <p>Relay 스케줄러는 꺼 두고 {@code runOnce()}를 직접 불러, 한 번 돌 때마다 무슨 일이 일어나는지 확인한다.
 * 기다리는 시간만 줄였다(타임아웃 300ms, 재시도 기준 5ms). 횟수와 판정은 기본값 그대로다.
 */
@TestPropertySource(properties = {
        "partflow.erp.timeout-ms=300",
        "partflow.erp.retry.base-ms=5",
        "partflow.erp.retry.max-ms=40"})
class OutboxRelayTest extends ErpIntegrationTest {

    @Autowired
    OutboxRelay relay;

    @Autowired
    OutboxRecorder recorder;

    // ---------- 성공 ----------

    @Test
    void 대기_중인_전표를_보내면_SENT가_되고_ERP에_저장된다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        assertThat(outboxStatus(id)).isEqualTo("PENDING");

        assertThat(relay.runOnce()).isEqualTo(1);

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM interface_outbox WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("sent_at")).isNotNull();
        assertThat(row.get("locked_until")).isNull();
        assertThat(row.get("retry_count")).isEqualTo(0);
        // 가상 ERP가 실제로 받아 저장했다.
        assertThat(mockErp.documentCount()).isEqualTo(1);
        assertThat(mockErp.payloadValue(outboxKey(id), "$.itemCode")).isEqualTo("P-MTR");
        assertThat(mockErp.payloadValue(outboxKey(id), "$.qty")).isEqualTo("58");
        // 연계 로그 한 줄
        Map<String, Object> logRow = jdbc.queryForMap("SELECT * FROM interface_log WHERE outbox_id = ?", id);
        assertThat(logRow.get("http_status")).isEqualTo(201);
        assertThat(logRow.get("error")).isNull();
        // 이벤트
        assertThat(eventCollector.of(ErpEvents.Sent.class)).singleElement().satisfies(event -> {
            assertThat(event.outboxId()).isEqualTo(id);
            assertThat(event.eventType()).isEqualTo("PURCHASE_ORDER");
            assertThat(event.idempotencyKey()).isEqualTo(outboxKey(id));
        });
        // 보낸 행은 다시 집히지 않는다.
        assertThat(relay.runOnce()).isZero();
    }

    @Test
    void 한_번에_20건까지만_집는다() throws Exception {
        for (int i = 0; i < 25; i++) {
            sentOrder("P-MTR", 1);
        }

        assertThat(relay.runOnce()).isEqualTo(20);
        assertThat(count("interface_outbox WHERE status = 'SENT'")).isEqualTo(20);
        assertThat(relay.runOnce()).isEqualTo(5);
        assertThat(count("interface_outbox WHERE status = 'SENT'")).isEqualTo(25);
        assertThat(mockErp.documentCount()).isEqualTo(25);
    }

    // ---------- 실패와 재시도 (FR-ERP-03) ----------

    @Test
    void ERP가_계속_500이면_다섯_번_보내고_FAILED가_된다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        mockErp.faults(1.0, "ERROR_500", 0, 1);

        // 1~4번째 실패: RETRY, retry_count가 하나씩 오른다.
        for (int attempt = 1; attempt <= 4; attempt++) {
            assertThat(relay.runOnce()).isEqualTo(1);
            Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count, last_error FROM interface_outbox WHERE id = ?", id);
            assertThat(row.get("status")).isEqualTo("RETRY");
            assertThat(row.get("retry_count")).isEqualTo(attempt);
            assertThat(row.get("last_error")).isEqualTo("HTTP 500");
            Thread.sleep(60);   // 재시도 간격(최대 40ms)이 지나길 기다린다
        }
        // 5번째 실패: FAILED
        assertThat(relay.runOnce()).isEqualTo(1);
        Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count FROM interface_outbox WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("FAILED");
        assertThat(row.get("retry_count")).isEqualTo(5);

        // 시도마다 로그 한 줄, 모두 500
        assertThat(jdbc.queryForList("SELECT http_status FROM interface_log WHERE outbox_id = ? ORDER BY id", Integer.class, id))
                .containsExactly(500, 500, 500, 500, 500);
        // ERP에는 저장되지 않았다.
        assertThat(mockErp.documentCount()).isZero();
        // FAILED 이벤트는 한 번
        assertThat(eventCollector.of(ErpEvents.Failed.class)).singleElement().satisfies(event -> {
            assertThat(event.outboxId()).isEqualTo(id);
            assertThat(event.retryCount()).isEqualTo(5);
            assertThat(event.lastError()).isEqualTo("HTTP 500");
        });
        // FAILED는 자동으로 다시 보내지 않는다.
        Thread.sleep(60);
        assertThat(relay.runOnce()).isZero();
    }

    @Test
    void 재시도_시각이_되지_않은_행은_집지_않는다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        mockErp.faults(1.0, "ERROR_500", 0, 1);
        relay.runOnce();
        jdbc.update("UPDATE interface_outbox SET next_retry_at = ? WHERE id = ?", LocalDateTime.now().plusHours(1), id);

        assertThat(relay.runOnce()).isZero();
        assertThat(outboxStatus(id)).isEqualTo("RETRY");
    }

    @Test
    void 실패했다가_ERP가_회복되면_다음_시도에서_SENT가_된다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        mockErp.faults(1.0, "ERROR_500", 0, 1);
        relay.runOnce();
        assertThat(outboxStatus(id)).isEqualTo("RETRY");

        mockErp.noFaults();
        Thread.sleep(60);
        relay.runOnce();

        assertThat(outboxStatus(id)).isEqualTo("SENT");
        assertThat(jdbc.queryForList("SELECT http_status FROM interface_log WHERE outbox_id = ? ORDER BY id", Integer.class, id))
                .containsExactly(500, 201);
        assertThat(mockErp.documentCount()).isEqualTo(1);
    }

    // ---------- 타임아웃: 처리는 됐는데 응답을 못 받은 경우 ----------

    @Test
    void 타임아웃이면_ERP에는_저장됐어도_실패로_보고_다시_보내며_409를_받아_SENT가_된다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        mockErp.faults(1.0, "TIMEOUT", 1000, 1);   // 응답 지연 1초 > 전송 타임아웃 300ms

        // 1) 타임아웃: 부품다있소는 실패로 본다. 하지만 ERP는 이미 저장했다.
        relay.runOnce();
        assertThat(outboxStatus(id)).isEqualTo("RETRY");
        assertThat(mockErp.documentCount()).isEqualTo(1);
        Map<String, Object> first = jdbc.queryForMap("SELECT http_status, error, duration_ms FROM interface_log WHERE outbox_id = ?", id);
        assertThat(first.get("http_status")).isNull();   // 응답을 받지 못했다
        assertThat((String) first.get("error")).isNotBlank();

        // 2) 다시 보낸다. ERP는 같은 키라 "이미 받았다"(409)고 답하고, 부품다있소는 SENT로 처리한다.
        mockErp.faults(0.0, "TIMEOUT", 0, 1);
        Thread.sleep(60);
        relay.runOnce();

        assertThat(outboxStatus(id)).isEqualTo("SENT");
        assertThat(jdbc.queryForList("SELECT http_status FROM interface_log WHERE outbox_id = ? ORDER BY id", Integer.class, id))
                .containsExactly(null, 409);
        // 두 번 보냈지만 ERP에는 한 건뿐이다(중복 0건).
        assertThat(mockErp.documentCount()).isEqualTo(1);
    }

    // ---------- 잠금(SENDING)과 결과 기록 ----------

    @Test
    void 전송_중에_멈춘_행은_잠금_시간이_지나면_다시_집힌다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        // 전송 중에 앱이 죽은 상황: SENDING인 채로 남았고 잠금 시간이 이미 지났다.
        jdbc.update("UPDATE interface_outbox SET status = 'SENDING', locked_until = ? WHERE id = ?",
                LocalDateTime.now().minusSeconds(1), id);

        assertThat(relay.runOnce()).isEqualTo(1);

        assertThat(outboxStatus(id)).isEqualTo("SENT");
    }

    @Test
    void 잠금_시간이_남은_SENDING_행은_집지_않는다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        jdbc.update("UPDATE interface_outbox SET status = 'SENDING', locked_until = ? WHERE id = ?",
                LocalDateTime.now().plusSeconds(30), id);

        assertThat(relay.runOnce()).isZero();

        assertThat(outboxStatus(id)).isEqualTo("SENDING");
        assertThat(mockErp.documentCount()).isZero();
    }

    @Test
    void 집으면_SENDING이_되고_잠금_시각이_30초_뒤로_적힌다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        mockErp.faults(1.0, "TIMEOUT", 600, 1);

        // 전송이 300ms 타임아웃으로 끝나기 전에 다른 연결에서 상태를 본다.
        Thread sender = new Thread(() -> relay.runOnce());
        sender.start();
        Thread.sleep(120);
        String statusDuring = outboxStatus(id);
        LocalDateTime lockedUntil = jdbc.queryForObject("SELECT locked_until FROM interface_outbox WHERE id = ?",
                LocalDateTime.class, id);
        LocalDateTime seenAt = LocalDateTime.now();
        sender.join();

        assertThat(statusDuring).isEqualTo("SENDING");
        // 집은 시각 + 30초. (시각은 DB의 NOW()가 아니라 앱의 시계로 적는다.)
        assertThat(Duration.between(seenAt, lockedUntil).toMillis()).isBetween(27_000L, 30_000L);
    }

    @Test
    void SENDING이_아닌_행에는_전송_결과를_기록하지_않는다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        relay.runOnce();
        assertThat(outboxStatus(id)).isEqualTo("SENT");

        // 잠금 만료로 다시 집혀 이미 처리된 뒤에, 늦게 도착한 실패 결과가 기록되려는 상황
        recorder.record(id, new SendResult(Outcome.RETRYABLE, 500, "HTTP 500", 10));

        assertThat(outboxStatus(id)).isEqualTo("SENT");
        assertThat(count("interface_log WHERE outbox_id = " + id)).isEqualTo(1);
    }

    @Test
    void 다시_보내도_같은_결과인_거절은_재시도_없이_곧바로_FAILED다() throws Exception {
        long id = sentOrder("P-MTR", 58);
        jdbc.update("UPDATE interface_outbox SET status = 'SENDING', locked_until = ? WHERE id = ?",
                LocalDateTime.now().plusSeconds(30), id);

        recorder.record(id, new SendResult(Outcome.REJECTED, 400, "HTTP 400", 12));

        Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count, last_error FROM interface_outbox WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("FAILED");
        assertThat(row.get("retry_count")).isEqualTo(0);
        assertThat(row.get("last_error")).isEqualTo("HTTP 400");
        assertThat(jdbc.queryForMap("SELECT http_status, duration_ms FROM interface_log WHERE outbox_id = ?", id))
                .containsEntry("http_status", 400).containsEntry("duration_ms", 12);
        assertThat(eventCollector.of(ErpEvents.Failed.class)).hasSize(1);
    }

    // ---------- 여러 유형 ----------

    @Test
    void 업무_흐름에서_생긴_네_가지_전표가_모두_ERP에_간다() throws Exception {
        long orderOutbox = sentOrder("P-MTR", 58);                 // 구매오더
        stock("P-TIR", 4);                                          // 구매오더 + 매입전표
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");                                        // 자재출고 전표
        String canceled = json(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/purchase-orders").contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"P-PNL\",\"qty\":4,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}")))
                .get("poNo").asText();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/purchase-orders/" + canceled + "/send"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/purchase-orders/" + canceled + "/cancel"));

        while (relay.runOnce() > 0) {
            // 대기 행이 없어질 때까지 돈다
        }

        List<String> types = jdbc.queryForList("SELECT event_type FROM interface_outbox ORDER BY id", String.class);
        assertThat(types).containsExactly("PURCHASE_ORDER", "PURCHASE_ORDER", "GOODS_RECEIPT", "PRODUCTION_DONE",
                "PURCHASE_ORDER", "PURCHASE_ORDER_CANCEL");
        assertThat(count("interface_outbox WHERE status <> 'SENT'")).isZero();
        assertThat(mockErp.documentCount()).isEqualTo(6);
        assertThat(outboxStatus(orderOutbox)).isEqualTo("SENT");
    }
}
