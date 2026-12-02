package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** FR-MRP-06: 자동 발주가 SENT가 되면 Outbox PURCHASE_ORDER를 적재한다. */
class MrpOutboxTest extends MrpIntegrationTest {

    @AfterEach
    void restoreMasterData() {
        jdbc.update("""
                INSERT INTO item_supplier (item_id, supplier_id, unit_price, priority)
                SELECT i.id, s.id, 60000.00, 1 FROM item i, supplier s
                WHERE i.item_code = 'P-MTR' AND s.supplier_code = 'SUP-04'
                  AND NOT EXISTS (SELECT 1 FROM item_supplier x WHERE x.item_id = i.id AND x.supplier_id = s.id)
                """);
    }

    @Test
    void 자동_발주_6건마다_구매오더_전표가_적재된다() throws Exception {
        createGoldenPlans();

        runMrp();

        assertThat(count("interface_outbox WHERE event_type = 'PURCHASE_ORDER' AND status = 'PENDING'")).isEqualTo(6);
        // 멱등키의 id가 실제 발주 id다(저장한 뒤에 이벤트를 내야 가능하다).
        assertThat(count("""
                interface_outbox o JOIN purchase_order po ON po.id = o.aggregate_id
                WHERE o.idempotency_key = CONCAT('PURCHASE_ORDER-', po.id)
                """)).isEqualTo(6);
        List<String> payloads = jdbc.queryForList("""
                SELECT o.payload FROM interface_outbox o JOIN purchase_order po ON po.id = o.aggregate_id
                ORDER BY po.po_no
                """, String.class);
        JsonNode bolts = objectMapper.readTree(payloads.get(1));
        assertThat(bolts.get("poNo").asText()).isEqualTo("PO-261201-0002");
        assertThat(bolts.get("itemCode").asText()).isEqualTo("P-BLT");
        assertThat(bolts.get("qty").asInt()).isEqualTo(800);
        assertThat(bolts.get("amount").decimalValue()).isEqualByComparingTo("160000");   // 800 × 200원
    }

    @Test
    void 사전_검사로_자동_발주가_막히면_전표도_적재되지_않는다() throws Exception {
        createGoldenPlans();
        jdbc.update("DELETE FROM item_supplier WHERE item_id = (SELECT id FROM item WHERE item_code = 'P-MTR')");

        assertThat(runMrp().get("status").asText()).isEqualTo("FAILED");

        assertThat(count("purchase_order")).isZero();
        assertThat(count("interface_outbox")).isZero();
    }
}
