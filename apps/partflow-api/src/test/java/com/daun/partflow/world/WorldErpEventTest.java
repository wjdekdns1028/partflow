package com.daun.partflow.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import com.daun.partflow.integration.application.OutboxRelay;
import com.daun.partflow.support.MockErpConfig;
import com.daun.partflow.support.MockErpServer;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * 요구사항 6.5의 ERP_SENT·ERP_FAILED. 실제 가상 ERP로 보내고, Relay는 runOnce()를 직접 부른다.
 * 기다리는 시간만 줄였다(재시도 기준 5ms). 횟수는 기본값(5번) 그대로다.
 */
@Import(MockErpConfig.class)
@TestPropertySource(properties = {
        "partflow.erp.timeout-ms=300",
        "partflow.erp.retry.base-ms=5",
        "partflow.erp.retry.max-ms=40"})
class WorldErpEventTest extends WorldIntegrationTest {

    @Autowired
    OutboxRelay relay;

    @Autowired
    MockErpServer mockErp;

    @BeforeEach
    void resetErp() {
        mockErp.reset();
    }

    @Test
    void ERP_SENT() throws Exception {
        long outboxId = sentOrder();
        world.drain();

        assertThat(relay.runOnce()).isEqualTo(1);

        List<JsonNode> events = world.drain("ERP_SENT");
        assertThat(events).hasSize(1);
        JsonNode payload = events.get(0).get("payload");
        assertThat(fields(payload)).containsExactly("outboxId", "eventType", "idempotencyKey");
        assertThat(payload.get("outboxId").asLong()).isEqualTo(outboxId);
        assertThat(payload.get("eventType").asText()).isEqualTo("PURCHASE_ORDER");
        assertThat(payload.get("idempotencyKey").asText()).isEqualTo(jdbc.queryForObject(
                "SELECT idempotency_key FROM interface_outbox WHERE id = ?", String.class, outboxId));
    }

    @Test
    void ERP_FAILED는_재시도_중에는_안_나가고_FAILED가_될_때_한_번_나간다() throws Exception {
        long outboxId = sentOrder();
        world.drain();
        mockErp.faults(1.0, "ERROR_500", 0, 1);

        for (int attempt = 1; attempt <= 4; attempt++) {
            assertThat(relay.runOnce()).isEqualTo(1);
            Thread.sleep(60);   // 재시도 간격(최대 40ms)이 지나길 기다린다
        }
        assertThat(world.drain()).as("RETRY 동안은 이벤트가 없다").isEmpty();

        assertThat(relay.runOnce()).isEqualTo(1);

        List<JsonNode> events = world.drain();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).get("type").asText()).isEqualTo("ERP_FAILED");
        JsonNode payload = events.get(0).get("payload");
        assertThat(fields(payload)).containsExactly("outboxId", "eventType", "retryCount", "lastError");
        assertThat(payload.get("outboxId").asLong()).isEqualTo(outboxId);
        assertThat(payload.get("eventType").asText()).isEqualTo("PURCHASE_ORDER");
        assertThat(payload.get("retryCount").asInt()).isEqualTo(5);
        assertThat(payload.get("lastError").asText()).isEqualTo("HTTP 500");
    }

    /** 수동 발주를 만들어 전송한다 → Outbox 1건. Outbox id를 돌려준다. */
    private long sentOrder() throws Exception {
        String poNo = json(mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"P-MTR\",\"qty\":8,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"))
                .andExpect(status().isCreated())).get("poNo").asText();
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());
        return jdbc.queryForObject("""
                SELECT o.id FROM interface_outbox o JOIN purchase_order po ON po.id = o.aggregate_id
                WHERE o.event_type = 'PURCHASE_ORDER' AND po.po_no = ?
                """, Long.class, poNo);
    }

    private static List<String> fields(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
