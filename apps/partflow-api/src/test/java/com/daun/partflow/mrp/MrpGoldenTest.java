package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.daun.partflow.purchase.domain.PurchaseOrderSentEvent;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * 요구사항 9.2 MRP 골든 테스트 (자동 발주 켬).
 *
 * <p>조건: 3.3 시드, 열린 발주 없음, 기준 시각 2026-12-01T06:00(시드의 업무 시각), horizon 72시간,
 * 생산계획 DA1-STD 10대·DA1-PRM 5대(둘 다 납기 2026-12-03T22:00).
 * 실제 MySQL 8에서 API로 계획을 등록하고 POST /api/mrp/runs로 배치 잡을 돌린다.
 */
@RecordApplicationEvents
class MrpGoldenTest extends MrpIntegrationTest {

    static final String NEED_BY = "2026-12-02T22:00:00";

    @Autowired
    ApplicationEvents applicationEvents;

    @Test
    void 첫_실행_결과가_9_2_표와_정확히_같다() throws Exception {
        createGoldenPlans();

        JsonNode run = runMrp();

        assertThat(run.get("runNo").asText()).isEqualTo("MRP-261201-001");
        assertThat(run.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(run.get("baseAt").asText()).isEqualTo("2026-12-01T06:00:00");
        assertThat(run.get("horizonHours").asInt()).isEqualTo(72);
        assertThat(run.get("plannedOrderCount").asInt()).isEqualTo(6);
        assertThat(run.get("lastError").isNull()).isTrue();

        Map<String, JsonNode> rows = results("MRP-261201-001");
        // 표의 행 순서(LLC, 품목코드)와 행 수
        assertThat(rows.keySet()).containsExactly("P-TIR", "P-BLT", "P-FAB", "P-FRM", "P-LEA", "P-MTR", "P-PNL");
        //            품목     LLC 총소요 현재고 안전재고 입고예정 순소요 발주량 order_by
        assertRow(rows, "P-TIR", 1, 60, 20, 8, 0, 48, 48, "2026-12-02T12:00:00");
        assertRow(rows, "P-BLT", 2, 900, 150, 50, 0, 800, 800, "2026-12-02T16:00:00");
        assertRow(rows, "P-FAB", 2, 20, 40, 4, 0, 0, 0, null);
        assertRow(rows, "P-FRM", 2, 30, 6, 5, 0, 29, 29, "2026-12-02T10:00:00");
        assertRow(rows, "P-LEA", 2, 10, 2, 2, 0, 10, 10, "2026-12-02T12:00:00");
        assertRow(rows, "P-MTR", 2, 60, 10, 8, 0, 58, 58, "2026-12-02T06:00:00");
        assertRow(rows, "P-PNL", 2, 60, 12, 8, 0, 56, 56, "2026-12-02T08:00:00");
        // need_by는 모두 2026-12-02T22:00, late는 없다.
        assertThat(rows.values()).allSatisfy(row -> {
            assertThat(row.get("needBy").asText()).isEqualTo(NEED_BY);
            assertThat(row.get("late").asBoolean()).isFalse();
        });
    }

    @Test
    void 첫_실행의_자동_발주는_발주량이_있는_6개_품목을_SENT로_만든다() throws Exception {
        createGoldenPlans();

        runMrp();

        List<Map<String, Object>> orders = jdbc.queryForList("""
                SELECT po.po_no, i.item_code, s.supplier_code, po.qty, po.received_qty, po.unit_price, po.status,
                       po.late, po.urgent, DATE_FORMAT(po.order_by, '%Y-%m-%dT%H:%i') AS order_by,
                       DATE_FORMAT(po.need_by, '%Y-%m-%dT%H:%i') AS need_by
                FROM purchase_order po
                JOIN item i ON i.id = po.item_id
                JOIN supplier s ON s.id = po.supplier_id
                ORDER BY po.po_no
                """);
        assertThat(orders).extracting(o -> o.get("po_no"), o -> o.get("item_code"), o -> o.get("supplier_code"),
                        o -> ((Number) o.get("qty")).intValue(), o -> o.get("status"), o -> o.get("order_by"))
                .containsExactly(
                        tuple("PO-261201-0001", "P-TIR", "SUP-05", 48, "SENT", "2026-12-02T12:00"),
                        tuple("PO-261201-0002", "P-BLT", "SUP-06", 800, "SENT", "2026-12-02T16:00"),
                        tuple("PO-261201-0003", "P-FRM", "SUP-01", 29, "SENT", "2026-12-02T10:00"),
                        tuple("PO-261201-0004", "P-LEA", "SUP-02", 10, "SENT", "2026-12-02T12:00"),
                        tuple("PO-261201-0005", "P-MTR", "SUP-04", 58, "SENT", "2026-12-02T06:00"),
                        tuple("PO-261201-0006", "P-PNL", "SUP-03", 56, "SENT", "2026-12-02T08:00"));
        assertThat(orders).allSatisfy(o -> {
            assertThat(o.get("need_by")).isEqualTo("2026-12-02T22:00");
            assertThat(((Number) o.get("received_qty")).intValue()).isZero();
            assertThat(o.get("late")).isEqualTo(false);
            assertThat(o.get("urgent")).isEqualTo(false);
        });
        // 단가는 item_supplier에서 가져온다(모터 6만 원).
        assertThat(orders.get(4).get("unit_price").toString()).isEqualTo("60000.00");
        // SENT가 될 때마다 앱 내부 이벤트가 나간다(Outbox·WebSocket은 M5·M6에서 여기에 붙는다).
        assertThat(applicationEvents.stream(PurchaseOrderSentEvent.class).map(PurchaseOrderSentEvent::poNo))
                .containsExactly("PO-261201-0001", "PO-261201-0002", "PO-261201-0003", "PO-261201-0004",
                        "PO-261201-0005", "PO-261201-0006");
    }

    @Test
    void 자동_발주_후_같은_조건으로_다시_돌리면_발주량이_전부_0이다() throws Exception {
        createGoldenPlans();
        runMrp();
        assertThat(count("purchase_order")).isEqualTo(6);

        JsonNode second = runMrp();

        assertThat(second.get("runNo").asText()).isEqualTo("MRP-261201-002");
        assertThat(second.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(second.get("plannedOrderCount").asInt()).isZero();

        Map<String, JsonNode> rows = results("MRP-261201-002");
        assertThat(rows).hasSize(7);
        assertThat(rows.values()).allSatisfy(row -> {
            assertThat(row.get("netReq").asInt()).isZero();
            assertThat(row.get("plannedQty").asInt()).isZero();
            assertThat(row.get("orderBy").isNull()).isTrue();
            assertThat(row.get("late").asBoolean()).isFalse();
        });
        // 첫 실행의 발주가 입고예정으로 잡혔다. 총소요와 현재고는 그대로다.
        assertThat(rows.get("P-TIR").get("scheduledReceipt").asInt()).isEqualTo(48);
        assertThat(rows.get("P-BLT").get("scheduledReceipt").asInt()).isEqualTo(800);
        assertThat(rows.get("P-FAB").get("scheduledReceipt").asInt()).isZero();
        assertThat(rows.get("P-FRM").get("scheduledReceipt").asInt()).isEqualTo(29);
        assertThat(rows.get("P-LEA").get("scheduledReceipt").asInt()).isEqualTo(10);
        assertThat(rows.get("P-MTR").get("scheduledReceipt").asInt()).isEqualTo(58);
        assertThat(rows.get("P-PNL").get("scheduledReceipt").asInt()).isEqualTo(56);
        assertThat(rows.get("P-BLT").get("grossReq").asInt()).isEqualTo(900);
        assertThat(rows.get("P-BLT").get("onHand").asInt()).isEqualTo(150);
        // 발주는 더 만들어지지 않았다.
        assertThat(count("purchase_order")).isEqualTo(6);
    }

    private void assertRow(Map<String, JsonNode> rows, String itemCode, int llc, int gross, int onHand, int safety,
            int scheduled, int net, int planned, String orderBy) {
        JsonNode row = rows.get(itemCode);
        assertThat(row).as(itemCode).isNotNull();
        assertThat(row.get("lowLevelCode").asInt()).as(itemCode + " LLC").isEqualTo(llc);
        assertThat(row.get("grossReq").asInt()).as(itemCode + " 총소요").isEqualTo(gross);
        assertThat(row.get("onHand").asInt()).as(itemCode + " 현재고").isEqualTo(onHand);
        assertThat(row.get("safetyStock").asInt()).as(itemCode + " 안전재고").isEqualTo(safety);
        assertThat(row.get("scheduledReceipt").asInt()).as(itemCode + " 입고예정").isEqualTo(scheduled);
        assertThat(row.get("netReq").asInt()).as(itemCode + " 순소요").isEqualTo(net);
        assertThat(row.get("plannedQty").asInt()).as(itemCode + " 발주량").isEqualTo(planned);
        if (orderBy == null) {
            assertThat(row.get("orderBy").isNull()).as(itemCode + " order_by").isTrue();
        } else {
            assertThat(row.get("orderBy").asText()).as(itemCode + " order_by").isEqualTo(orderBy);
        }
    }
}
