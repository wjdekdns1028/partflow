package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * 요구사항 4.7: 업무 데이터와 같은 트랜잭션으로 interface_outbox에 전송 대기 행을 적재한다.
 * 실제로 커밋하는 테스트라, 여기서 보이는 행은 업무와 함께 커밋된 것이다.
 */
class OutboxWriterTest extends ProductionIntegrationTest {

    // ---------- 구매오더 ----------

    @Test
    void 발주를_전송하면_구매오더_전표가_PENDING으로_적재된다() throws Exception {
        String poNo = createOrder("P-MTR", 58);
        assertThat(count("interface_outbox")).isZero();   // CREATED일 때는 아직 없다

        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM interface_outbox");
        Long poId = jdbc.queryForObject("SELECT id FROM purchase_order WHERE po_no = ?", Long.class, poNo);
        assertThat(row.get("event_type")).isEqualTo("PURCHASE_ORDER");
        assertThat(row.get("aggregate_id")).isEqualTo(poId);
        assertThat(row.get("idempotency_key")).isEqualTo("PURCHASE_ORDER-" + poId);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("retry_count")).isEqualTo(0);
        assertThat(row.get("sent_at")).isNull();
        assertThat(row.get("locked_until")).isNull();
        JsonNode payload = objectMapper.readTree(row.get("payload").toString());
        assertThat(payload.get("poNo").asText()).isEqualTo(poNo);
        assertThat(payload.get("supplierCode").asText()).isEqualTo("SUP-04");
        assertThat(payload.get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(payload.get("qty").asInt()).isEqualTo(58);
        assertThat(payload.get("unitPrice").decimalValue()).isEqualByComparingTo("60000");
        assertThat(payload.get("amount").decimalValue()).isEqualByComparingTo("3480000");   // 58 × 60,000
        assertThat(payload.get("needBy").asText()).isEqualTo("2026-12-02T22:00:00");
        // payload는 JSON 객체로 저장된다(문자열로 한 번 더 감싸지 않는다).
        assertThat(jdbc.queryForObject("SELECT JSON_TYPE(payload) FROM interface_outbox", String.class)).isEqualTo("OBJECT");
    }

    @Test
    void SENT_발주를_취소하면_취소_전표가_따로_적재된다() throws Exception {
        String poNo = createOrder("P-MTR", 58);
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());

        mvc.perform(post("/api/purchase-orders/" + poNo + "/cancel")).andExpect(status().isOk());

        Long poId = jdbc.queryForObject("SELECT id FROM purchase_order WHERE po_no = ?", Long.class, poNo);
        assertThat(jdbc.queryForList("SELECT idempotency_key FROM interface_outbox ORDER BY id", String.class))
                .containsExactly("PURCHASE_ORDER-" + poId, "PURCHASE_ORDER_CANCEL-" + poId);
        assertThat(jdbc.queryForObject(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(payload, '$.poNo')) FROM interface_outbox WHERE event_type = 'PURCHASE_ORDER_CANCEL'",
                String.class)).isEqualTo(poNo);
    }

    @Test
    void 전송_전에_취소한_발주는_ERP에_보낸_적이_없으므로_아무것도_적재하지_않는다() throws Exception {
        String poNo = createOrder("P-MTR", 58);

        mvc.perform(post("/api/purchase-orders/" + poNo + "/cancel")).andExpect(status().isOk());

        assertThat(count("interface_outbox")).isZero();
    }

    @Test
    void 허용되지_않은_전이로_실패한_전송은_적재하지_않는다() throws Exception {
        String poNo = createOrder("P-MTR", 58);
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());

        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isConflict());

        assertThat(count("interface_outbox")).isEqualTo(1);
    }

    // ---------- 매입전표 ----------

    @Test
    void 입고하면_합격_수량_기준_매입전표가_적재된다() throws Exception {
        String poNo = shippedOrder("P-MTR", 58, "DLV-1");
        jdbc.update("DELETE FROM interface_outbox");   // 발주 전표는 빼고 입고 전표만 본다

        mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryNo\":\"DLV-1\",\"passQty\":56,\"failQty\":2}"))
                .andExpect(status().isCreated());

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM interface_outbox");
        Long grId = jdbc.queryForObject("SELECT id FROM goods_receipt", Long.class);
        assertThat(row.get("event_type")).isEqualTo("GOODS_RECEIPT");
        assertThat(row.get("idempotency_key")).isEqualTo("GOODS_RECEIPT-" + grId);
        JsonNode payload = objectMapper.readTree(row.get("payload").toString());
        assertThat(payload.get("grNo").asText()).isEqualTo("GR-261201-0001");
        assertThat(payload.get("poNo").asText()).isEqualTo(poNo);
        assertThat(payload.get("supplierCode").asText()).isEqualTo("SUP-04");
        assertThat(payload.get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(payload.get("lotNo").asText()).isEqualTo("MTR-261201-001");
        assertThat(payload.get("passQty").asInt()).isEqualTo(56);
        assertThat(payload.get("amount").decimalValue()).isEqualByComparingTo("3360000");   // 합격 56 × 60,000 (불합격 제외)
    }

    @Test
    void 합격_0건인_입고는_전표를_적재하지_않는다() throws Exception {
        shippedOrder("P-MTR", 58, "DLV-1");
        jdbc.update("DELETE FROM interface_outbox");

        mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryNo\":\"DLV-1\",\"passQty\":0,\"failQty\":58}"))
                .andExpect(status().isCreated());

        assertThat(count("goods_receipt")).isEqualTo(1);
        assertThat(count("interface_outbox")).isZero();
    }

    @Test
    void 같은_입고를_다시_보내도_전표는_한_번만_적재된다() throws Exception {
        shippedOrder("P-MTR", 58, "DLV-1");
        jdbc.update("DELETE FROM interface_outbox");
        String body = "{\"deliveryNo\":\"DLV-1\",\"passQty\":58,\"failQty\":0}";

        mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        assertThat(count("interface_outbox")).isEqualTo(1);
    }

    @Test
    void 납품_등록은_전표를_만들지_않는다() throws Exception {
        shippedOrder("P-MTR", 58, "DLV-1");

        assertThat(jdbc.queryForList("SELECT event_type FROM interface_outbox", String.class))
                .containsExactly("PURCHASE_ORDER");
    }

    // ---------- 자재출고 전표 ----------

    @Test
    void 차를_만들면_투입_LOT_목록이_담긴_자재출고_전표가_적재된다() throws Exception {
        String planNo = plan("DA1-STD", 10, "2026-12-03T22:00:00");

        produced("DA1-STD");

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM interface_outbox");
        Long vehicleId = jdbc.queryForObject("SELECT id FROM vehicle", Long.class);
        assertThat(row.get("event_type")).isEqualTo("PRODUCTION_DONE");
        assertThat(row.get("idempotency_key")).isEqualTo("PRODUCTION_DONE-" + vehicleId);
        JsonNode payload = objectMapper.readTree(row.get("payload").toString());
        assertThat(payload.get("vin").asText()).isEqualTo("KDA1S000001");
        assertThat(payload.get("specCode").asText()).isEqualTo("DA1-STD");
        assertThat(payload.get("planNo").asText()).isEqualTo(planNo);
        assertThat(payload.get("materials")).hasSize(6);
        assertThat(payload.get("materials").get(0).get("itemCode").asText()).isEqualTo("P-BLT");
        assertThat(payload.get("materials").get(0).get("lotNo").asText()).isEqualTo("BLT-INIT-001");
        assertThat(payload.get("materials").get(0).get("qty").asInt()).isEqualTo(60);
    }

    @Test
    void 부품_부족으로_생산이_롤백되면_전표도_적재되지_않는다() throws Exception {
        // 같은 트랜잭션이라는 증거: 업무가 롤백되면 전송 대기 행도 함께 사라진다.
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");
        produced(null);   // 가죽을 다 쓴다 → 전표 1건
        assertThat(count("interface_outbox")).isEqualTo(1);

        produce(null).andExpect(status().isConflict());

        assertThat(count("vehicle")).isEqualTo(1);
        assertThat(count("interface_outbox")).isEqualTo(1);
    }

    @Test
    void 멱등키는_전표마다_다르고_겹치지_않는다() throws Exception {
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");
        produced("DA1-STD");
        String poNo = shippedOrder("P-MTR", 58, "DLV-1");
        mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"deliveryNo\":\"DLV-1\",\"passQty\":58,\"failQty\":0}")).andExpect(status().isCreated());

        List<String> keys = jdbc.queryForList("SELECT idempotency_key FROM interface_outbox", String.class);
        assertThat(keys).hasSize(4).doesNotHaveDuplicates();
        assertThat(keys).filteredOn(k -> k.startsWith("PRODUCTION_DONE-")).hasSize(2);
        assertThat(keys).filteredOn(k -> k.startsWith("PURCHASE_ORDER-")).hasSize(1);
        assertThat(keys).filteredOn(k -> k.startsWith("GOODS_RECEIPT-")).hasSize(1);
        assertThat(poNo).isNotBlank();
    }

    // ---------- 도우미 ----------

    private String createOrder(String itemCode, int qty) throws Exception {
        return json(mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"%s\",\"qty\":%d,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"
                        .formatted(itemCode, qty))).andExpect(status().isCreated())).get("poNo").asText();
    }

    /** 발주 → 전송 → 확인 → 납품 등록까지. */
    private String shippedOrder(String itemCode, int qty, String deliveryNo) throws Exception {
        String poNo = createOrder(itemCode, qty);
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/" + poNo + "/ack")).andExpect(status().isOk());
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deliveryNo":"%s","poNo":"%s","qty":%d,"shippedAt":"2026-12-02T09:00:00","eta":"2026-12-02T14:00:00"}
                                """.formatted(deliveryNo, poNo, qty)))
                .andExpect(status().isCreated());
        return poNo;
    }
}
