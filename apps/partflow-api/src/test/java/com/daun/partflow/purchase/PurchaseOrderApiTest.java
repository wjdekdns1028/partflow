package com.daun.partflow.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.purchase.domain.PurchaseOrderCanceledEvent;
import com.daun.partflow.purchase.domain.PurchaseOrderSentEvent;
import com.daun.partflow.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/** FR-PO-01~05. 시드의 업무 시각은 2026-12-01T06:00, 모터(P-MTR)의 리드타임은 16시간. */
@RecordApplicationEvents
class PurchaseOrderApiTest extends IntegrationTest {

    @Autowired
    ApplicationEvents applicationEvents;

    // ---------- 수동 발주 (FR-PO-03) ----------

    @Test
    void 수동_발주는_기본_협력사와_단가로_CREATED_발주를_만든다() throws Exception {
        order("P-MTR", 58, "2026-12-02T22:00:00", false)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.poNo").value("PO-261201-0001"))
                .andExpect(jsonPath("$.supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.itemCode").value("P-MTR"))
                .andExpect(jsonPath("$.qty").value(58))
                .andExpect(jsonPath("$.receivedQty").value(0))
                .andExpect(jsonPath("$.shippableQty").value(58))
                .andExpect(jsonPath("$.unitPrice").value(60000.00))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.urgent").value(false))
                .andExpect(jsonPath("$.late").value(false))
                .andExpect(jsonPath("$.orderBy").value("2026-12-02T06:00:00"))   // need_by − 16시간
                .andExpect(jsonPath("$.needBy").value("2026-12-02T22:00:00"));
    }

    @Test
    void 리드타임이_모자라면_order_by는_현재_업무_시각이고_late다() throws Exception {
        // 지금 06:00, 16시간 뒤는 22:00. 그보다 이른 20:00까지 필요하다고 하면 이미 늦었다.
        order("P-MTR", 10, "2026-12-01T20:00:00", true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderBy").value("2026-12-01T06:00:00"))
                .andExpect(jsonPath("$.late").value(true))
                .andExpect(jsonPath("$.urgent").value(true));
    }

    @Test
    void 구매_품목이_아니면_409_ITEM_NOT_ORDERABLE이다() throws Exception {
        order("A-SEAT", 1, "2026-12-02T22:00:00", false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_ORDERABLE"))
                .andExpect(jsonPath("$.details.itemCode").value("A-SEAT"));
    }

    @Test
    void 기본_협력사가_없으면_409_ITEM_NOT_ORDERABLE이다() throws Exception {
        createItem("P-NOSUP", null);

        order("P-NOSUP", 1, "2026-12-02T22:00:00", false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_ORDERABLE"))
                .andExpect(jsonPath("$.details.reason").value("기본 협력사가 없습니다"));
    }

    @Test
    void 기본_협력사의_단가가_없으면_409_ITEM_NOT_ORDERABLE이다() throws Exception {
        createItem("P-NOPRC", "SUP-04");   // 협력사는 있지만 item_supplier(단가)가 없다

        order("P-NOPRC", 1, "2026-12-02T22:00:00", false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_ORDERABLE"))
                .andExpect(jsonPath("$.details.reason").value("기본 협력사의 단가가 없습니다"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order", Integer.class)).isZero();
    }

    @Test
    void 비활성_품목은_409_ITEM_INACTIVE다() throws Exception {
        createItem("P-OLD", "SUP-04");
        mvc.perform(delete("/api/items/P-OLD")).andExpect(status().isNoContent());

        order("P-OLD", 1, "2026-12-02T22:00:00", false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_INACTIVE"));
    }

    @Test
    void 없는_품목이면_404이고_수량이_1보다_작으면_400이다() throws Exception {
        order("P-NONE", 1, "2026-12-02T22:00:00", false).andExpect(status().isNotFound());
        order("P-MTR", 0, "2026-12-02T22:00:00", false)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // ---------- 전송·확인·취소 (FR-PO-02·04·05) ----------

    @Test
    void 전송하면_SENT가_되고_이벤트가_나간다() throws Exception {
        order("P-MTR", 58, "2026-12-02T22:00:00", false);

        mvc.perform(post("/api/purchase-orders/PO-261201-0001/send"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"));

        assertThat(applicationEvents.stream(PurchaseOrderSentEvent.class).map(PurchaseOrderSentEvent::poNo))
                .containsExactly("PO-261201-0001");
    }

    @Test
    void 협력사가_확인하면_ACKED가_된다() throws Exception {
        sentOrder();

        mvc.perform(post("/api/purchase-orders/PO-261201-0001/ack"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKED"));
    }

    @Test
    void 전송_전에_확인하면_409_INVALID_STATE다() throws Exception {
        order("P-MTR", 58, "2026-12-02T22:00:00", false);

        mvc.perform(post("/api/purchase-orders/PO-261201-0001/ack"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    @Test
    void 두_번_전송하면_409_INVALID_STATE다() throws Exception {
        sentOrder();

        mvc.perform(post("/api/purchase-orders/PO-261201-0001/send"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    @Test
    void CREATED에서_취소하면_ERP_이벤트_없이_CANCELED다() throws Exception {
        order("P-MTR", 58, "2026-12-02T22:00:00", false);

        mvc.perform(post("/api/purchase-orders/PO-261201-0001/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));

        assertThat(applicationEvents.stream(PurchaseOrderCanceledEvent.class)).isEmpty();
    }

    @Test
    void SENT에서_취소하면_CANCELED이고_취소_이벤트가_나간다() throws Exception {
        sentOrder();

        mvc.perform(post("/api/purchase-orders/PO-261201-0001/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));

        assertThat(applicationEvents.stream(PurchaseOrderCanceledEvent.class).map(PurchaseOrderCanceledEvent::poNo))
                .containsExactly("PO-261201-0001");
    }

    @Test
    void 확인된_발주는_취소할_수_없다() throws Exception {
        sentOrder();
        mvc.perform(post("/api/purchase-orders/PO-261201-0001/ack")).andExpect(status().isOk());

        mvc.perform(post("/api/purchase-orders/PO-261201-0001/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    @Test
    void 없는_발주면_404다() throws Exception {
        mvc.perform(post("/api/purchase-orders/PO-999999-0001/send")).andExpect(status().isNotFound());
        mvc.perform(post("/api/purchase-orders/PO-999999-0001/ack")).andExpect(status().isNotFound());
        mvc.perform(post("/api/purchase-orders/PO-999999-0001/cancel")).andExpect(status().isNotFound());
    }

    // ---------- 조회 (FR-PO-01) ----------

    @Test
    void 협력사는_자기_발주만_상태로_걸러_조회한다() throws Exception {
        order("P-MTR", 58, "2026-12-02T22:00:00", false);   // 0001 SUP-04 → SENT
        order("P-MTR", 10, "2026-12-02T22:00:00", false);   // 0002 SUP-04 → CREATED
        order("P-TIR", 48, "2026-12-02T22:00:00", false);   // 0003 SUP-05 → SENT
        mvc.perform(post("/api/purchase-orders/PO-261201-0001/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/PO-261201-0003/send")).andExpect(status().isOk());

        mvc.perform(get("/api/suppliers/SUP-04/purchase-orders").param("status", "SENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].poNo").value("PO-261201-0001"))
                .andExpect(jsonPath("$.content[0].shippableQty").value(58))
                .andExpect(jsonPath("$.content[0].urgent").value(false))
                .andExpect(jsonPath("$.content[0].late").value(false));

        // status를 여러 개 줄 수 있다.
        mvc.perform(get("/api/suppliers/SUP-04/purchase-orders").param("status", "SENT", "CREATED"))
                .andExpect(jsonPath("$.totalElements").value(2));
        // 없으면 전체
        mvc.perform(get("/api/suppliers/SUP-04/purchase-orders"))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/suppliers/SUP-99/purchase-orders")).andExpect(status().isNotFound());
    }

    @Test
    void 관리자는_전체_발주를_상태와_품목으로_걸러_조회한다() throws Exception {
        order("P-MTR", 58, "2026-12-02T22:00:00", false);
        order("P-TIR", 48, "2026-12-02T22:00:00", false);
        mvc.perform(post("/api/purchase-orders/PO-261201-0002/send")).andExpect(status().isOk());

        mvc.perform(get("/api/purchase-orders"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/purchase-orders").param("itemCode", "P-TIR"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].supplierCode").value("SUP-05"));
        mvc.perform(get("/api/purchase-orders").param("status", "CREATED"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].itemCode").value("P-MTR"));
        mvc.perform(get("/api/purchase-orders").param("status", "NOPE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // ---------- 도우미 ----------

    private ResultActions order(String itemCode, int qty, String needBy, boolean urgent) throws Exception {
        return mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"%s\",\"qty\":%d,\"needBy\":\"%s\",\"urgent\":%s}"
                        .formatted(itemCode, qty, needBy, urgent)));
    }

    private void sentOrder() throws Exception {
        order("P-MTR", 58, "2026-12-02T22:00:00", false).andExpect(status().isCreated());
        mvc.perform(post("/api/purchase-orders/PO-261201-0001/send")).andExpect(status().isOk());
    }

    private void createItem(String itemCode, String supplierCode) throws Exception {
        String supplier = supplierCode == null ? "null" : "\"" + supplierCode + "\"";
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemCode":"%s","shortCode":"T","name":"테스트 부품","itemType":"PART",
                                 "procurementType":"BUY","leadTimeHours":8,"safetyStock":0,"lotSize":1,
                                 "defaultSupplierCode":%s}
                                """.formatted(itemCode, supplier)))
                .andExpect(status().isCreated());
    }
}
