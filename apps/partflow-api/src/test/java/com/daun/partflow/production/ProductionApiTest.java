package com.daun.partflow.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.production.domain.ProductionEvents.CarProduced;
import com.daun.partflow.production.domain.ProductionEvents.LineResumed;
import com.daun.partflow.production.domain.ProductionEvents.LineStopped;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** FR-PRD-01~04. 업무 시각은 2026-12-01T06:00. */
class ProductionApiTest extends ProductionIntegrationTest {

    // ---------- 생산 성공 (FR-PRD-02·04) ----------

    @Test
    void 차를_만들면_LOT을_차감하고_투입_기록과_재고_이력을_남긴다() throws Exception {
        String planNo = plan("DA1-STD", 10, "2026-12-03T22:00:00");

        JsonNode car = produced("DA1-STD");

        assertThat(car.get("vin").asText()).isEqualTo("KDA1S000001");
        assertThat(car.get("specCode").asText()).isEqualTo("DA1-STD");
        assertThat(car.get("planNo").asText()).isEqualTo(planNo);
        assertThat(car.get("producedAt").asText()).isEqualTo("2026-12-01T06:00:00");
        // 응답의 LOT 목록: STD 1대분(가죽은 없다)
        assertThat(car.get("lots")).extracting(l -> l.get("itemCode").asText(), l -> l.get("lotNo").asText(),
                        l -> l.get("qty").asInt())
                .containsExactly(
                        tuple("P-BLT", "BLT-INIT-001", 60),
                        tuple("P-FAB", "FAB-INIT-001", 2),
                        tuple("P-FRM", "FRM-INIT-001", 2),
                        tuple("P-MTR", "MTR-INIT-001", 4),
                        tuple("P-PNL", "PNL-INIT-001", 4),
                        tuple("P-TIR", "TIR-INIT-001", 4));

        // 재고 차감
        assertThat(onHand("P-BLT")).isEqualTo(90);
        assertThat(onHand("P-FAB")).isEqualTo(38);
        assertThat(onHand("P-FRM")).isEqualTo(4);
        assertThat(onHand("P-MTR")).isEqualTo(6);
        assertThat(onHand("P-PNL")).isEqualTo(8);
        assertThat(onHand("P-TIR")).isEqualTo(16);
        assertThat(onHand("P-LEA")).isEqualTo(2);
        // lot_consumption: 품목 6개, LOT 하나씩
        assertThat(count("lot_consumption")).isEqualTo(6);
        // inventory_tx: ISSUE 6줄, 출고는 음수, 참조는 차량
        List<Map<String, Object>> txs = jdbc.queryForList("""
                SELECT i.item_code, tx.qty, tx.ref_type, tx.ref_id FROM inventory_tx tx JOIN item i ON i.id = tx.item_id
                WHERE tx.tx_type = 'ISSUE' ORDER BY i.item_code
                """);
        Long vehicleId = jdbc.queryForObject("SELECT id FROM vehicle WHERE vin = 'KDA1S000001'", Long.class);
        assertThat(txs).extracting(t -> t.get("item_code"), t -> t.get("qty"))
                .containsExactly(tuple("P-BLT", -60), tuple("P-FAB", -2), tuple("P-FRM", -2), tuple("P-MTR", -4),
                        tuple("P-PNL", -4), tuple("P-TIR", -4));
        assertThat(txs).allSatisfy(t -> {
            assertThat(t.get("ref_type")).isEqualTo("VEHICLE");
            assertThat(t.get("ref_id")).isEqualTo(vehicleId);
        });
        // 계획 진척: 10대 중 1대 → IN_PROGRESS
        Map<String, Object> plan = jdbc.queryForMap("SELECT produced_qty, status FROM production_plan WHERE plan_no = ?", planNo);
        assertThat(plan.get("produced_qty")).isEqualTo(1);
        assertThat(plan.get("status")).isEqualTo("IN_PROGRESS");
        // 이벤트
        assertThat(eventCollector.of(CarProduced.class)).singleElement().satisfies(event -> {
            assertThat(event.vin()).isEqualTo("KDA1S000001");
            assertThat(event.specCode()).isEqualTo("DA1-STD");
            assertThat(event.planNo()).isEqualTo(planNo);
            assertThat(event.recall()).isFalse();
        });
        assertStockInvariants();
    }

    @Test
    void 한_차에_LOT_두_개가_섞여_들어가면_LOT마다_투입_기록을_남긴다() throws Exception {
        // 볼트: INIT 150개 + 새 LOT 100개. 모터: INIT 10개 + 새 LOT 4개. 차 1대에 볼트 60, 모터 4.
        String newBolts = stock("P-BLT", 100);
        String newMotors = stock("P-MTR", 4);
        assertThat(newBolts).isEqualTo("BLT-261201-001");
        plan("DA1-STD", 10, "2026-12-03T22:00:00");

        produced("DA1-STD");   // 1호차: 볼트 INIT 150 → 90, 모터 INIT 10 → 6
        produced("DA1-STD");   // 2호차: 볼트 INIT 90 → 30, 모터 INIT 6 → 2
        JsonNode third = produced("DA1-STD");   // 3호차: INIT이 모자라 새 LOT에서 이어서 꺼낸다

        // 응답: 볼트와 모터가 LOT 두 개씩(먼저 온 INIT LOT이 앞)
        assertThat(third.get("vin").asText()).isEqualTo("KDA1S000003");
        assertThat(third.get("lots")).extracting(l -> l.get("itemCode").asText(), l -> l.get("lotNo").asText(),
                        l -> l.get("qty").asInt())
                .containsExactly(
                        tuple("P-BLT", "BLT-INIT-001", 30),
                        tuple("P-BLT", "BLT-261201-001", 30),
                        tuple("P-FAB", "FAB-INIT-001", 2),
                        tuple("P-FRM", "FRM-INIT-001", 2),
                        tuple("P-MTR", "MTR-INIT-001", 2),
                        tuple("P-MTR", newMotors, 2),
                        tuple("P-PNL", "PNL-INIT-001", 4),
                        tuple("P-TIR", "TIR-INIT-001", 4));

        // lot_consumption: 3호차의 볼트는 LOT별로 두 행(30 + 30), 모터도 두 행(2 + 2)
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT i.item_code, l.lot_no, lc.qty
                FROM lot_consumption lc
                JOIN vehicle v ON v.id = lc.vehicle_id
                JOIN lot l ON l.id = lc.lot_id
                JOIN item i ON i.id = lc.item_id
                WHERE v.vin = 'KDA1S000003' AND i.item_code IN ('P-BLT', 'P-MTR')
                ORDER BY i.item_code, l.received_at, l.id
                """);
        assertThat(rows).extracting(r -> r.get("item_code"), r -> r.get("lot_no"), r -> r.get("qty"))
                .containsExactly(
                        tuple("P-BLT", "BLT-INIT-001", 30),
                        tuple("P-BLT", "BLT-261201-001", 30),
                        tuple("P-MTR", "MTR-INIT-001", 2),
                        tuple("P-MTR", newMotors, 2));
        // 3호차의 투입 기록은 모두 8행(품목 6개 중 2개가 LOT 두 개), 볼트 합은 60
        assertThat(count("lot_consumption lc JOIN vehicle v ON v.id = lc.vehicle_id WHERE v.vin = 'KDA1S000003'"))
                .isEqualTo(8);
        assertThat(jdbc.queryForObject("""
                SELECT SUM(lc.qty) FROM lot_consumption lc JOIN vehicle v ON v.id = lc.vehicle_id
                JOIN item i ON i.id = lc.item_id WHERE v.vin = 'KDA1S000003' AND i.item_code = 'P-BLT'
                """, Integer.class)).isEqualTo(60);
        // 재고 이력도 LOT별로 두 줄
        assertThat(jdbc.queryForList("""
                SELECT tx.qty FROM inventory_tx tx JOIN vehicle v ON v.id = tx.ref_id AND tx.ref_type = 'VEHICLE'
                JOIN item i ON i.id = tx.item_id WHERE v.vin = 'KDA1S000003' AND i.item_code = 'P-BLT' ORDER BY tx.id
                """, Integer.class)).containsExactly(-30, -30);
        // 먼저 온 LOT은 다 써서 DEPLETED, 새 LOT은 남았다.
        assertThat(jdbc.queryForMap("SELECT remaining_qty, status FROM lot WHERE lot_no = 'BLT-INIT-001'"))
                .containsEntry("remaining_qty", 0).containsEntry("status", "DEPLETED");
        assertThat(jdbc.queryForMap("SELECT remaining_qty, status FROM lot WHERE lot_no = 'BLT-261201-001'"))
                .containsEntry("remaining_qty", 70).containsEntry("status", "AVAILABLE");
        assertThat(onHand("P-BLT")).isEqualTo(70);
        assertStockInvariants();
    }

    @Test
    void 계획_수량을_다_채우면_DONE이고_더_만들_수_없다() throws Exception {
        String planNo = plan("DA1-STD", 1, "2026-12-03T22:00:00");

        produced("DA1-STD");

        assertThat(jdbc.queryForObject("SELECT status FROM production_plan WHERE plan_no = ?", String.class, planNo))
                .isEqualTo("DONE");
        produce("DA1-STD").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_OPEN_PLAN"));
        assertThat(count("vehicle")).isEqualTo(1);
    }

    // ---------- 계획 선택 (FR-PRD-01) ----------

    @Test
    void specCode_없이_부르면_납기순으로_만들_수_있는_첫_계획을_골라_생산한다() throws Exception {
        String prmPlan = plan("DA1-PRM", 5, "2026-12-02T22:00:00");   // 납기가 더 이르다
        String stdPlan = plan("DA1-STD", 10, "2026-12-03T22:00:00");

        // 1) 가장 이른 계획(PRM)을 만들 수 있으므로 PRM을 만든다. 가죽 2개를 다 쓴다.
        JsonNode first = produced(null);
        assertThat(first.get("vin").asText()).isEqualTo("KDA1P000001");
        assertThat(first.get("planNo").asText()).isEqualTo(prmPlan);
        assertThat(onHand("P-LEA")).isZero();

        // 2) PRM 계획은 아직 열려 있지만 가죽이 없다. 건너뛰고 만들 수 있는 STD 계획으로 만든다.
        JsonNode second = produced(null);
        assertThat(second.get("vin").asText()).isEqualTo("KDA1S000002");   // 순번은 사양 구분 없이 이어진다
        assertThat(second.get("specCode").asText()).isEqualTo("DA1-STD");
        assertThat(second.get("planNo").asText()).isEqualTo(stdPlan);

        // 만들 수 있는 계획이 있었으므로 라인은 멈추지 않았다.
        assertThat(lineStatus()).isEqualTo("RUNNING");
        assertThat(eventCollector.of(LineStopped.class)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT produced_qty FROM production_plan WHERE plan_no = ?", Integer.class, prmPlan))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT produced_qty FROM production_plan WHERE plan_no = ?", Integer.class, stdPlan))
                .isEqualTo(1);
    }

    @Test
    void 열린_계획이_없으면_409_NO_OPEN_PLAN이다() throws Exception {
        produce(null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_OPEN_PLAN"));

        // 다른 사양의 계획만 있을 때 사양을 지정해도 같다.
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produce("DA1-PRM").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_OPEN_PLAN"));
        // 계획이 없는 것은 부품 부족이 아니므로 라인은 그대로다.
        assertThat(lineStatus()).isEqualTo("RUNNING");
    }

    @Test
    void 없는_사양이면_404다() throws Exception {
        produce("DA1-NONE").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- 부품 부족과 라인 (FR-PRD-03) ----------

    @Test
    void specCode_없이_불렀고_열린_계획을_전부_못_만들면_409와_함께_라인이_한_번만_정지한다() throws Exception {
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");
        produced(null);                       // 가죽 2개를 다 쓴다
        int vehiclesBefore = count("vehicle");
        int boltsBefore = onHand("P-BLT");

        produce(null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.message").value("부품이 부족합니다"))
                .andExpect(jsonPath("$.details.missing.length()").value(1))
                .andExpect(jsonPath("$.details.missing[0].itemCode").value("P-LEA"))
                .andExpect(jsonPath("$.details.missing[0].required").value(2))
                .andExpect(jsonPath("$.details.missing[0].available").value(0));

        // 라인 정지, 이유 기록
        mvc.perform(get("/api/line-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("STOPPED"))
                .andExpect(jsonPath("$.reason").value("부품 부족: P-LEA"));
        // 실패한 생산은 아무것도 남기지 않았다(전체 롤백).
        assertThat(count("vehicle")).isEqualTo(vehiclesBefore);
        assertThat(onHand("P-BLT")).isEqualTo(boltsBefore);

        // 정지 상태에서 또 실패해도 LINE_STOPPED는 다시 나가지 않는다.
        produce(null).andExpect(status().isConflict());
        produce(null).andExpect(status().isConflict());
        assertThat(eventCollector.of(LineStopped.class)).singleElement().satisfies(event -> {
            assertThat(event.reason()).isEqualTo("부품 부족: P-LEA");
            assertThat(event.missing()).singleElement().satisfies(m -> {
                assertThat(m.itemCode()).isEqualTo("P-LEA");
                assertThat(m.required()).isEqualTo(2);
                assertThat(m.available()).isZero();
            });
        });
        assertStockInvariants();
    }

    @Test
    void 부족한_부품_목록은_가장_이른_계획_기준이다() throws Exception {
        // 두 계획 모두 못 만들게 한다. 차 두 대를 만들고 나면 볼트 30(60 필요), 모터 2(4 필요), 가죽 0이다.
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-PRM");   // 가죽 0, 볼트 90, 모터 6
        produced("DA1-STD");   // 볼트 30, 모터 2

        produce(null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                // 가장 이른 계획은 PRM이다. PRM 기준으로 모자란 것: 볼트, 가죽, 모터(품목코드순).
                // 가죽은 STD에는 필요 없는 부품이라, 목록에 가죽이 있다는 것이 PRM 기준이라는 뜻이다.
                .andExpect(jsonPath("$.details.missing.length()").value(3))
                .andExpect(jsonPath("$.details.missing[0].itemCode").value("P-BLT"))
                .andExpect(jsonPath("$.details.missing[0].required").value(60))
                .andExpect(jsonPath("$.details.missing[0].available").value(30))
                .andExpect(jsonPath("$.details.missing[1].itemCode").value("P-LEA"))
                .andExpect(jsonPath("$.details.missing[1].required").value(2))
                .andExpect(jsonPath("$.details.missing[1].available").value(0))
                .andExpect(jsonPath("$.details.missing[2].itemCode").value("P-MTR"))
                .andExpect(jsonPath("$.details.missing[2].required").value(4))
                .andExpect(jsonPath("$.details.missing[2].available").value(2));
        assertThat(lineStatus()).isEqualTo("STOPPED");
    }

    @Test
    void specCode를_지정한_생산이_부족으로_실패하면_409만_주고_라인_상태는_바꾸지_않는다() throws Exception {
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-PRM");   // 가죽 2개를 다 쓴다

        produce("DA1-PRM")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.details.missing[0].itemCode").value("P-LEA"));

        // 그 사양만 못 만드는 것이므로 라인은 가동 중이고 이벤트도 없다.
        assertThat(lineStatus()).isEqualTo("RUNNING");
        assertThat(eventCollector.of(LineStopped.class)).isEmpty();
        // 다른 사양은 계속 만들 수 있다.
        produced("DA1-STD");
    }

    @Test
    void 지정한_사양만_열려_있어_전부_못_만드는_상황이어도_지정_호출이면_라인을_세우지_않는다() throws Exception {
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");   // 열린 계획은 PRM뿐
        produced("DA1-PRM");

        produce("DA1-PRM").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(lineStatus()).isEqualTo("RUNNING");
        assertThat(eventCollector.of(LineStopped.class)).isEmpty();
    }

    @Test
    void 정지한_라인은_specCode_없는_생산이_성공하면_재개한다() throws Exception {
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");
        produced(null);
        produce(null).andExpect(status().isConflict());
        assertThat(lineStatus()).isEqualTo("STOPPED");

        stock("P-LEA", 2);        // 가죽이 들어왔다
        produced(null);

        mvc.perform(get("/api/line-status"))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.reason").doesNotExist());
        assertThat(eventCollector.of(LineResumed.class)).hasSize(1);
        // 가동 중에 또 성공해도 재개 이벤트는 다시 나가지 않는다. (세 번째 차에 필요한 부품을 채운다.)
        stock("P-LEA", 2);
        stock("P-BLT", 100);
        stock("P-MTR", 10);
        produced(null);
        assertThat(eventCollector.of(LineResumed.class)).hasSize(1);
    }

    @Test
    void 정지한_라인은_specCode를_지정한_생산이_성공해도_재개한다() throws Exception {
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");
        produced(null);
        produce(null).andExpect(status().isConflict());
        assertThat(lineStatus()).isEqualTo("STOPPED");

        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");

        assertThat(lineStatus()).isEqualTo("RUNNING");
        assertThat(eventCollector.of(LineResumed.class)).hasSize(1);
    }

    @Test
    void 정지한_라인에서_지정_호출이_실패하면_정지_상태_그대로다() throws Exception {
        plan("DA1-PRM", 5, "2026-12-02T22:00:00");
        produced(null);
        produce(null).andExpect(status().isConflict());

        produce("DA1-PRM").andExpect(status().isConflict());

        assertThat(lineStatus()).isEqualTo("STOPPED");
        assertThat(eventCollector.of(LineStopped.class)).hasSize(1);
        assertThat(eventCollector.of(LineResumed.class)).isEmpty();
    }

    @Test
    void 라인_상태를_조회한다() throws Exception {
        mvc.perform(get("/api/line-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.changedAt").value("2026-12-01T06:00:00"));
    }
}
