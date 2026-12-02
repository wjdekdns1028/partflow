package com.daun.partflow.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.daun.partflow.support.MockErpConfig;
import com.daun.partflow.support.MockErpServer;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

/** ERP 연계 통합 테스트의 바탕. 실제 가상 ERP 앱이 같은 JVM에 떠 있고, 부품다있소는 HTTP로 전표를 보낸다. */
@Import(MockErpConfig.class)
abstract class ErpIntegrationTest extends ProductionIntegrationTest {

    @Autowired
    protected MockErpServer mockErp;

    @BeforeEach
    void resetErp() {
        mockErp.reset();
    }

    /** 수동 발주를 만들고 전송한다 → Outbox PURCHASE_ORDER 1건이 PENDING으로 적재된다. Outbox id를 돌려준다. */
    protected long sentOrder(String itemCode, int qty) throws Exception {
        String poNo = json(mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"%s\",\"qty\":%d,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"
                        .formatted(itemCode, qty))).andExpect(status().isCreated())).get("poNo").asText();
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());
        return jdbc.queryForObject("""
                SELECT o.id FROM interface_outbox o JOIN purchase_order po ON po.id = o.aggregate_id
                WHERE o.event_type = 'PURCHASE_ORDER' AND po.po_no = ?
                """, Long.class, poNo);
    }

    protected String outboxStatus(long outboxId) {
        return jdbc.queryForObject("SELECT status FROM interface_outbox WHERE id = ?", String.class, outboxId);
    }

    protected String outboxKey(long outboxId) {
        return jdbc.queryForObject("SELECT idempotency_key FROM interface_outbox WHERE id = ?", String.class, outboxId);
    }
}
