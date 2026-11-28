package com.daun.partflow.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.purchase.domain.DeliveryDelayedEvent;
import com.daun.partflow.purchase.domain.TruckDepartedEvent;
import com.daun.partflow.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * FR-DLV-01·02. 바탕 발주: 모터(P-MTR, SUP-04) 58개, need_by 2026-12-02T22:00, 번호 PO-261201-0001.
 */
@RecordApplicationEvents
class DeliveryApiTest extends IntegrationTest {

    static final String PO = "PO-261201-0001";

    @Autowired
    ApplicationEvents applicationEvents;

    // ---------- 납품 등록 (FR-DLV-01) ----------

    @Test
    void 확인된_발주에_납품을_등록하면_운송_중이_되고_발주는_SHIPPED다() throws Exception {
        ackedOrder(58);

        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.deliveryNo").value("DLV-SUP-04-0001"))
                .andExpect(jsonPath("$.poNo").value(PO))
                .andExpect(jsonPath("$.supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.itemCode").value("P-MTR"))
                .andExpect(jsonPath("$.qty").value(58))
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.late").value(false))
                .andExpect(jsonPath("$.poStatus").value("SHIPPED"));

        assertThat(applicationEvents.stream(TruckDepartedEvent.class)).singleElement().satisfies(event -> {
            assertThat(event.deliveryNo()).isEqualTo("DLV-SUP-04-0001");
            assertThat(event.supplierCode()).isEqualTo("SUP-04");
            assertThat(event.itemCode()).isEqualTo("P-MTR");
            assertThat(event.qty()).isEqualTo(58);
            assertThat(event.late()).isFalse();
        });
    }

    @Test
    void 도착_예정이_need_by보다_늦으면_late다() throws Exception {
        ackedOrder(58);

        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T20:00:00", "2026-12-03T01:00:00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.late").value(true));

        assertThat(applicationEvents.stream(TruckDepartedEvent.class)).singleElement()
                .satisfies(event -> assertThat(event.late()).isTrue());
    }

    @Test
    void 확인_전인_발주에는_납품을_등록할_수_없다() throws Exception {
        order(58);
        mvc.perform(post("/api/purchase-orders/" + PO + "/send")).andExpect(status().isOk());

        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    @Test
    void 운송_중인_발주에_또_등록하면_409다_한_발주에_운송_중_납품은_1건() throws Exception {
        ackedOrder(58);
        deliver("DLV-SUP-04-0001", PO, 30, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isCreated());

        deliver("DLV-SUP-04-0002", PO, 28, "2026-12-02T10:00:00", "2026-12-02T15:00:00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));

        assertThat(count("delivery")).isEqualTo(1);
    }

    @Test
    void 출하_가능_잔량을_넘으면_400_QTY_MISMATCH다() throws Exception {
        ackedOrder(58);

        deliver("DLV-SUP-04-0001", PO, 59, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("QTY_MISMATCH"))
                .andExpect(jsonPath("$.details.shippableQty").value(58));

        // 실패했으므로 발주는 그대로 ACKED다.
        flush();
        assertThat(jdbc.queryForObject("SELECT status FROM purchase_order WHERE po_no = ?", String.class, PO))
                .isEqualTo("ACKED");
    }

    @Test
    void 운송_중_수량은_출하_가능_잔량에서_빠진다() throws Exception {
        ackedOrder(58);
        deliver("DLV-SUP-04-0001", PO, 30, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isCreated());

        mvc.perform(get("/api/suppliers/SUP-04/purchase-orders").param("status", "SHIPPED"))
                .andExpect(jsonPath("$.content[0].shippableQty").value(28));   // 58 − 0 − 30
    }

    @Test
    void 도착_예정이_출하보다_이르면_400이다() throws Exception {
        ackedOrder(58);

        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T08:00:00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.eta").exists());
    }

    @Test
    void 없는_발주면_404이고_수량이_1보다_작으면_400이다() throws Exception {
        deliver("DLV-SUP-04-0001", "PO-999999-0001", 1, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isNotFound());
        deliver("DLV-SUP-04-0001", PO, 0, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // ---------- 멱등 ----------

    @Test
    void 같은_deliveryNo로_같은_내용을_다시_보내면_200이고_납품은_한_건이다() throws Exception {
        ackedOrder(58);
        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isCreated());

        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryNo").value("DLV-SUP-04-0001"))
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.poStatus").value("SHIPPED"));

        assertThat(count("delivery")).isEqualTo(1);
        // 재요청은 이벤트도 다시 내지 않는다.
        assertThat(applicationEvents.stream(TruckDepartedEvent.class)).hasSize(1);
    }

    @Test
    void 같은_deliveryNo인데_수량이_다르면_409_IDEMPOTENCY_CONFLICT다() throws Exception {
        ackedOrder(58);
        deliver("DLV-SUP-04-0001", PO, 30, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isCreated());

        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"))
                .andExpect(jsonPath("$.details.qty").value(30));

        flush();
        assertThat(jdbc.queryForObject("SELECT qty FROM delivery WHERE delivery_no = 'DLV-SUP-04-0001'",
                Integer.class)).isEqualTo(30);
    }

    @Test
    void 같은_deliveryNo인데_발주가_다르면_409_IDEMPOTENCY_CONFLICT다() throws Exception {
        ackedOrder(58);                                       // PO-0001
        order(10);                                            // PO-0002
        mvc.perform(post("/api/purchase-orders/PO-261201-0002/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/PO-261201-0002/ack")).andExpect(status().isOk());
        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isCreated());

        deliver("DLV-SUP-04-0001", "PO-261201-0002", 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

        // 두 번째 발주는 건드리지 않았다.
        flush();
        assertThat(jdbc.queryForObject("SELECT status FROM purchase_order WHERE po_no = 'PO-261201-0002'",
                String.class)).isEqualTo("ACKED");
    }

    // ---------- 납품 지연 (FR-DLV-02) ----------

    @Test
    void 지연시키면_도착_예정이_바뀌고_late를_다시_계산한다() throws Exception {
        ackedOrder(58);
        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T15:00:00", "2026-12-02T20:00:00")
                .andExpect(jsonPath("$.late").value(false));

        // +6시간이면 need_by(22:00)를 넘긴다.
        delay("DLV-SUP-04-0001", "2026-12-03T02:00:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eta").value("2026-12-03T02:00:00"))
                .andExpect(jsonPath("$.late").value(true))
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));

        assertThat(applicationEvents.stream(DeliveryDelayedEvent.class)).singleElement().satisfies(event -> {
            assertThat(event.deliveryNo()).isEqualTo("DLV-SUP-04-0001");
            assertThat(event.late()).isTrue();
        });
    }

    @Test
    void 새_도착_예정이_기존보다_늦지_않으면_400이다() throws Exception {
        ackedOrder(58);
        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00");

        delay("DLV-SUP-04-0001", "2026-12-02T14:00:00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.newEta").exists());
    }

    @Test
    void 이미_도착한_납품은_지연시킬_수_없다() throws Exception {
        ackedOrder(58);
        deliver("DLV-SUP-04-0001", PO, 58, "2026-12-02T09:00:00", "2026-12-02T14:00:00");
        flush();
        jdbc.update("UPDATE delivery SET status = 'ARRIVED' WHERE delivery_no = 'DLV-SUP-04-0001'");
        flushAndClear();

        delay("DLV-SUP-04-0001", "2026-12-02T20:00:00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    @Test
    void 없는_납품을_지연시키면_404다() throws Exception {
        delay("DLV-NONE", "2026-12-02T20:00:00").andExpect(status().isNotFound());
    }

    // ---------- 도우미 ----------

    private void order(int qty) throws Exception {
        mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemCode\":\"P-MTR\",\"qty\":%d,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"
                                .formatted(qty)))
                .andExpect(status().isCreated());
    }

    /** 발주를 만들고 전송·확인까지 마친다(PO-261201-0001, ACKED). */
    private void ackedOrder(int qty) throws Exception {
        order(qty);
        mvc.perform(post("/api/purchase-orders/" + PO + "/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/" + PO + "/ack")).andExpect(status().isOk());
    }

    private ResultActions deliver(String deliveryNo, String poNo, int qty, String shippedAt, String eta)
            throws Exception {
        return mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                .content("{\"deliveryNo\":\"%s\",\"poNo\":\"%s\",\"qty\":%d,\"shippedAt\":\"%s\",\"eta\":\"%s\"}"
                        .formatted(deliveryNo, poNo, qty, shippedAt, eta)));
    }

    private ResultActions delay(String deliveryNo, String newEta) throws Exception {
        return mvc.perform(post("/api/deliveries/" + deliveryNo + "/delay").contentType(MediaType.APPLICATION_JSON)
                .content("{\"newEta\":\"%s\"}".formatted(newEta)));
    }

    private int count(String table) {
        flush();
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
