package com.daun.partflow.receiving;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.receiving.domain.GoodsReceivedEvent;
import com.daun.partflow.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * FR-GR-01~03. 바탕: 모터(P-MTR, SUP-04, 초기재고 10) 발주 58개(PO-261201-0001)를
 * 납품 DLV-SUP-04-0001로 58개 보낸 상태. 업무 시각은 2026-12-01T06:00.
 */
@RecordApplicationEvents
class GoodsReceiptApiTest extends IntegrationTest {

    static final String PO = "PO-261201-0001";
    static final String DLV = "DLV-SUP-04-0001";

    @Autowired
    ApplicationEvents applicationEvents;

    // ---------- 입고 (FR-GR-01) ----------

    @Test
    void 전량_합격이면_LOT이_생기고_재고가_늘고_발주가_RECEIVED다() throws Exception {
        shippedOrder(58, 58);

        receive(DLV, 58, 0)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grNo").value("GR-261201-0001"))
                .andExpect(jsonPath("$.lotNo").value("MTR-261201-001"))
                .andExpect(jsonPath("$.passQty").value(58))
                .andExpect(jsonPath("$.failQty").value(0))
                .andExpect(jsonPath("$.poNo").value(PO))
                .andExpect(jsonPath("$.poStatus").value("RECEIVED"))
                .andExpect(jsonPath("$.onHandQty").value(68));   // 초기재고 10 + 58
        flush();

        // 1) goods_receipt
        Map<String, Object> gr = jdbc.queryForMap("SELECT * FROM goods_receipt WHERE gr_no = 'GR-261201-0001'");
        assertThat(gr.get("pass_qty")).isEqualTo(58);
        assertThat(gr.get("on_hand_after")).isEqualTo(68);
        // 2) LOT (AVAILABLE)
        Map<String, Object> lot = jdbc.queryForMap("""
                SELECT l.*, s.supplier_code FROM lot l JOIN supplier s ON s.id = l.supplier_id
                WHERE l.lot_no = 'MTR-261201-001'
                """);
        assertThat(lot.get("status")).isEqualTo("AVAILABLE");
        assertThat(lot.get("received_qty")).isEqualTo(58);
        assertThat(lot.get("remaining_qty")).isEqualTo(58);
        assertThat(lot.get("supplier_code")).isEqualTo("SUP-04");
        assertThat(lot.get("goods_receipt_id")).isEqualTo(gr.get("id"));
        assertThat(gr.get("lot_id")).isEqualTo(lot.get("id"));
        // 3) inventory
        assertThat(onHand("P-MTR")).isEqualTo(68);
        // 4) inventory_tx (GR, +58)
        Map<String, Object> tx = jdbc.queryForMap("SELECT * FROM inventory_tx WHERE ref_type = 'GR'");
        assertThat(tx.get("tx_type")).isEqualTo("GR");
        assertThat(tx.get("qty")).isEqualTo(58);
        assertThat(tx.get("lot_id")).isEqualTo(lot.get("id"));
        assertThat(tx.get("ref_id")).isEqualTo(gr.get("id"));
        // 5) delivery ARRIVED, 발주 RECEIVED
        assertThat(jdbc.queryForObject("SELECT status FROM delivery WHERE delivery_no = ?", String.class, DLV))
                .isEqualTo("ARRIVED");
        assertThat(jdbc.queryForObject("SELECT received_qty FROM purchase_order WHERE po_no = ?", Integer.class, PO))
                .isEqualTo(58);
        // 재고 = AVAILABLE LOT 잔량 합
        assertStockMatchesLots();
    }

    @Test
    void 입고하면_당시_재고를_담은_이벤트가_나간다() throws Exception {
        shippedOrder(58, 58);

        receive(DLV, 56, 2).andExpect(status().isCreated());

        assertThat(applicationEvents.stream(GoodsReceivedEvent.class)).singleElement().satisfies(event -> {
            assertThat(event.grNo()).isEqualTo("GR-261201-0001");
            assertThat(event.deliveryNo()).isEqualTo(DLV);
            assertThat(event.lotNo()).isEqualTo("MTR-261201-001");
            assertThat(event.itemCode()).isEqualTo("P-MTR");
            assertThat(event.passQty()).isEqualTo(56);
            assertThat(event.failQty()).isEqualTo(2);
            assertThat(event.onHandQty()).isEqualTo(66);
        });
    }

    @Test
    void 불합격이_있으면_합격_수량만_반영하고_발주는_PARTIAL이다() throws Exception {
        shippedOrder(58, 58);

        receive(DLV, 56, 2)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.passQty").value(56))
                .andExpect(jsonPath("$.failQty").value(2))
                .andExpect(jsonPath("$.poStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.onHandQty").value(66));
        flush();

        assertThat(jdbc.queryForObject("SELECT received_qty FROM purchase_order WHERE po_no = ?", Integer.class, PO))
                .isEqualTo(56);
        assertThat(jdbc.queryForObject("SELECT received_qty FROM lot WHERE lot_no = 'MTR-261201-001'", Integer.class))
                .isEqualTo(56);
        assertStockMatchesLots();
    }

    @Test
    void 합격_0건이면_LOT과_재고_이력을_만들지_않고_재고도_그대로다() throws Exception {
        shippedOrder(58, 58);

        receive(DLV, 0, 58)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNo").doesNotExist())
                .andExpect(jsonPath("$.poStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.onHandQty").value(10));
        flush();

        assertThat(count("lot")).isEqualTo(7);
        assertThat(count("inventory_tx WHERE ref_type = 'GR'")).isZero();
        assertThat(onHand("P-MTR")).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT status FROM delivery WHERE delivery_no = ?", String.class, DLV))
                .isEqualTo("ARRIVED");
        assertThat(jdbc.queryForObject("SELECT lot_id FROM goods_receipt", Long.class)).isNull();
    }

    @Test
    void 합격과_불합격의_합이_납품_수량과_다르면_400_QTY_MISMATCH이고_아무것도_바뀌지_않는다() throws Exception {
        shippedOrder(58, 58);

        receive(DLV, 50, 2)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("QTY_MISMATCH"))
                .andExpect(jsonPath("$.details.deliveryQty").value(58));
        flush();

        assertThat(count("goods_receipt")).isZero();
        assertThat(count("lot")).isEqualTo(7);
        assertThat(onHand("P-MTR")).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT status FROM delivery WHERE delivery_no = ?", String.class, DLV))
                .isEqualTo("IN_TRANSIT");
    }

    @Test
    void 없는_납품이면_404이고_음수_수량이면_400이다() throws Exception {
        receive("DLV-NONE", 1, 0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        receive(DLV, -1, 59).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void 번호의_날짜는_업무_시각_기준이다() throws Exception {
        shippedOrder(58, 58);

        mvc.perform(post("/api/goods-receipts").header("X-Sim-Time", "2026-12-02T14:00:00")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryNo\":\"%s\",\"passQty\":58,\"failQty\":0}".formatted(DLV)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grNo").value("GR-261202-0001"))
                .andExpect(jsonPath("$.lotNo").value("MTR-261202-001"));
        flush();

        assertThat(jdbc.queryForObject("SELECT DATE_FORMAT(received_at, '%Y-%m-%dT%H:%i') FROM lot WHERE lot_no = 'MTR-261202-001'",
                String.class)).isEqualTo("2026-12-02T14:00");
    }

    // ---------- 보충 납품 (완료 기준) ----------

    @Test
    void 불합격이_있는_입고_뒤_보충_납품으로_발주가_PARTIAL에서_SHIPPED를_거쳐_RECEIVED가_된다() throws Exception {
        shippedOrder(58, 58);
        receive(DLV, 56, 2).andExpect(jsonPath("$.poStatus").value("PARTIAL"));
        assertThat(poStatus()).isEqualTo("PARTIAL");

        // 출하 가능 잔량은 2개다. 3개를 보내면 넘는다.
        deliver("DLV-SUP-04-0002", 3).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("QTY_MISMATCH"));
        // 보충 납품 2개 → SHIPPED
        deliver("DLV-SUP-04-0002", 2).andExpect(status().isCreated()).andExpect(jsonPath("$.poStatus").value("SHIPPED"));
        assertThat(poStatus()).isEqualTo("SHIPPED");

        // 보충분 입고 → RECEIVED
        receive("DLV-SUP-04-0002", 2, 0)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grNo").value("GR-261201-0002"))
                .andExpect(jsonPath("$.lotNo").value("MTR-261201-002"))
                .andExpect(jsonPath("$.poStatus").value("RECEIVED"))
                .andExpect(jsonPath("$.onHandQty").value(68));
        assertThat(poStatus()).isEqualTo("RECEIVED");
        assertThat(jdbc.queryForObject("SELECT received_qty FROM purchase_order WHERE po_no = ?", Integer.class, PO))
                .isEqualTo(58);
        assertStockMatchesLots();

        // 끝난 발주에는 더 납품할 수 없다.
        deliver("DLV-SUP-04-0003", 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    // ---------- 멱등 (FR-GR-02, 완료 기준) ----------

    @Test
    void 같은_deliveryNo로_납품과_입고를_각각_두_번_보내도_LOT과_재고는_한_번만_늘어난다() throws Exception {
        orderAndAck(58);

        // 납품 2회
        deliver(DLV, 58).andExpect(status().isCreated());
        deliver(DLV, 58).andExpect(status().isOk());
        assertThat(count("delivery")).isEqualTo(1);

        // 입고 2회
        String first = body(receive(DLV, 56, 2).andExpect(status().isCreated()));
        String second = body(receive(DLV, 56, 2).andExpect(status().isOk()));

        // 두 번째 응답은 200이고 본문이 처음과 완전히 같다.
        assertThat(second).isEqualTo(first);
        // LOT은 하나만 늘었다(시드 7 + 1).
        assertThat(count("lot")).isEqualTo(8);
        assertThat(count("lot WHERE lot_no LIKE 'MTR-2612%'")).isEqualTo(1);
        // 재고는 한 번만 늘었다(10 + 56).
        assertThat(onHand("P-MTR")).isEqualTo(66);
        // 입고 기록과 재고 이력도 한 건씩이다.
        assertThat(count("goods_receipt")).isEqualTo(1);
        assertThat(count("inventory_tx WHERE ref_type = 'GR'")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT received_qty FROM purchase_order WHERE po_no = ?", Integer.class, PO))
                .isEqualTo(56);
        // 이벤트도 한 번만 나갔다.
        assertThat(applicationEvents.stream(GoodsReceivedEvent.class)).hasSize(1);
        assertStockMatchesLots();
    }

    @Test
    void 발주_상태와_재고가_그_뒤에_바뀌어도_재요청의_본문은_처음과_같다() throws Exception {
        shippedOrder(58, 58);
        String first = body(receive(DLV, 56, 2).andExpect(status().isCreated()));

        // 보충 납품과 입고로 발주는 RECEIVED, 재고는 68이 된다.
        deliver("DLV-SUP-04-0002", 2).andExpect(status().isCreated());
        receive("DLV-SUP-04-0002", 2, 0).andExpect(status().isCreated());
        assertThat(poStatus()).isEqualTo("RECEIVED");
        assertThat(onHand("P-MTR")).isEqualTo(68);

        // 첫 입고를 다시 보내면 그때의 값(PARTIAL, 66)을 그대로 돌려준다.
        String replay = body(receive(DLV, 56, 2).andExpect(status().isOk())
                .andExpect(jsonPath("$.poStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.onHandQty").value(66)));
        assertThat(replay).isEqualTo(first);
    }

    @Test
    void 같은_deliveryNo인데_수량이_다르면_409_IDEMPOTENCY_CONFLICT이고_아무것도_바뀌지_않는다() throws Exception {
        shippedOrder(58, 58);
        receive(DLV, 56, 2).andExpect(status().isCreated());

        receive(DLV, 58, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"))
                .andExpect(jsonPath("$.details.passQty").value(56))
                .andExpect(jsonPath("$.details.failQty").value(2));
        // 합은 맞지 않는 수량이어도 이미 입고된 건이면 QTY_MISMATCH가 아니라 충돌이다.
        receive(DLV, 1, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

        assertThat(count("goods_receipt")).isEqualTo(1);
        assertThat(count("lot")).isEqualTo(8);
        assertThat(onHand("P-MTR")).isEqualTo(66);
    }

    // ---------- 도우미 ----------

    private void orderAndAck(int qty) throws Exception {
        mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemCode\":\"P-MTR\",\"qty\":%d,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"
                                .formatted(qty)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/purchase-orders/" + PO + "/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/" + PO + "/ack")).andExpect(status().isOk());
    }

    /** 발주 → 전송 → 확인 → 납품(DLV-SUP-04-0001)까지. 발주는 SHIPPED. */
    private void shippedOrder(int orderQty, int deliveryQty) throws Exception {
        orderAndAck(orderQty);
        deliver(DLV, deliveryQty).andExpect(status().isCreated());
    }

    private ResultActions deliver(String deliveryNo, int qty) throws Exception {
        return mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"deliveryNo":"%s","poNo":"%s","qty":%d,"shippedAt":"2026-12-02T09:00:00","eta":"2026-12-02T14:00:00"}
                        """.formatted(deliveryNo, PO, qty)));
    }

    private ResultActions receive(String deliveryNo, int passQty, int failQty) throws Exception {
        return mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"deliveryNo\":\"%s\",\"passQty\":%d,\"failQty\":%d}".formatted(deliveryNo, passQty, failQty)));
    }

    private String body(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String poStatus() {
        flush();
        return jdbc.queryForObject("SELECT status FROM purchase_order WHERE po_no = ?", String.class, PO);
    }

    private int onHand(String itemCode) {
        flush();
        return jdbc.queryForObject("""
                SELECT inv.on_hand_qty FROM inventory inv JOIN item i ON i.id = inv.item_id WHERE i.item_code = ?
                """, Integer.class, itemCode);
    }

    private int count(String tableAndWhere) {
        flush();
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + tableAndWhere, Integer.class);
    }

    /** 요구사항 3.2: inventory.on_hand_qty는 항상 그 품목의 AVAILABLE LOT 잔량 합과 같다. */
    private void assertStockMatchesLots() {
        flush();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM inventory inv
                WHERE inv.on_hand_qty <> (SELECT COALESCE(SUM(l.remaining_qty), 0) FROM lot l
                                          WHERE l.item_id = inv.item_id AND l.status = 'AVAILABLE')
                """, Integer.class)).as("재고와 LOT 잔량 합이 다른 품목 수").isZero();
    }
}
