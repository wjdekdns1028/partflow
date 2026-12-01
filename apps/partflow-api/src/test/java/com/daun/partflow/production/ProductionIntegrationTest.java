package com.daun.partflow.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.support.CommittingIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 생산·추적·품질 통합 테스트의 공통 도우미. 모두 실제 API를 부르고 실제로 커밋한다.
 *
 * <p>시드 재고(차 1대분 필요 수량): 타이어 20(4), 볼트 150(60), 프레임 6(2), 직물 40(2, STD만),
 * 가죽 2(2, PRM만), 패널 12(4), 모터 10(4). 시드만으로는 STD 2대 또는 PRM 1대를 만들 수 있다.
 */
public abstract class ProductionIntegrationTest extends CommittingIntegrationTest {

    @Autowired
    protected ObjectMapper objectMapper;

    private final AtomicInteger deliverySeq = new AtomicInteger();

    /** 발주 → 전송 → 확인 → 납품 → 입고(전량 합격)를 실제 API로 거쳐 재고를 쌓는다. 새 LOT 번호를 돌려준다. */
    protected String stock(String itemCode, int qty) throws Exception {
        JsonNode po = json(mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"%s\",\"qty\":%d,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"
                        .formatted(itemCode, qty))).andExpect(status().isCreated()));
        String poNo = po.get("poNo").asText();
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/" + poNo + "/ack")).andExpect(status().isOk());
        String deliveryNo = "DLV-TEST-%04d".formatted(deliverySeq.incrementAndGet());
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deliveryNo":"%s","poNo":"%s","qty":%d,"shippedAt":"2026-12-01T06:00:00","eta":"2026-12-01T06:00:00"}
                                """.formatted(deliveryNo, poNo, qty)))
                .andExpect(status().isCreated());
        return json(mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"deliveryNo\":\"%s\",\"passQty\":%d,\"failQty\":0}".formatted(deliveryNo, qty)))
                .andExpect(status().isCreated())).get("lotNo").asText();
    }

    /** 생산계획 등록. 계획 번호를 돌려준다. */
    protected String plan(String specCode, int qty, String dueAt) throws Exception {
        return json(mvc.perform(post("/api/production-plans").contentType(MediaType.APPLICATION_JSON)
                .content("{\"specCode\":\"%s\",\"qty\":%d,\"dueAt\":\"%s\"}".formatted(specCode, qty, dueAt)))
                .andExpect(status().isCreated())).get("planNo").asText();
    }

    /** POST /api/vehicles. specCode가 null이면 본문 없이 부른다(서버가 계획을 고른다). */
    protected ResultActions produce(String specCode) throws Exception {
        return specCode == null
                ? mvc.perform(post("/api/vehicles"))
                : mvc.perform(post("/api/vehicles").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"specCode\":\"%s\"}".formatted(specCode)));
    }

    /** 생산에 성공해야 하는 호출. 응답 본문을 돌려준다. */
    protected JsonNode produced(String specCode) throws Exception {
        return json(produce(specCode).andExpect(status().isCreated()));
    }

    protected JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    protected int onHand(String itemCode) {
        return jdbc.queryForObject("""
                SELECT inv.on_hand_qty FROM inventory inv JOIN item i ON i.id = inv.item_id WHERE i.item_code = ?
                """, Integer.class, itemCode);
    }

    protected int count(String tableAndWhere) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + tableAndWhere, Integer.class);
    }

    protected String lineStatus() {
        return jdbc.queryForObject("SELECT status FROM line_status WHERE id = 1", String.class);
    }

    /** 요구사항 3.2: inventory.on_hand_qty는 항상 그 품목의 AVAILABLE LOT 잔량 합과 같다. 음수도 없다. */
    protected void assertStockInvariants() {
        assertThat(count("""
                inventory inv WHERE inv.on_hand_qty <> (SELECT COALESCE(SUM(l.remaining_qty), 0) FROM lot l
                                                        WHERE l.item_id = inv.item_id AND l.status = 'AVAILABLE')
                """)).as("재고와 AVAILABLE LOT 잔량 합이 다른 품목 수").isZero();
        assertThat(count("inventory WHERE on_hand_qty < 0")).as("음수 재고").isZero();
        assertThat(count("lot WHERE remaining_qty < 0")).as("음수 LOT 잔량").isZero();
    }
}
