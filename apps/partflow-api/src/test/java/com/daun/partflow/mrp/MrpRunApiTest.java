package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.mrp.application.StaleMrpRunCleaner;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** FR-MRP-01·02·05·06·07: 실행 제어, 대상 계획, 자동 발주 사전 검사, 재시작, 조회. */
class MrpRunApiTest extends MrpIntegrationTest {

    @Autowired
    StaleMrpRunCleaner staleMrpRunCleaner;

    /** 사전 검사 테스트가 지운 단가·기본 협력사를 시드 값으로 되돌린다. */
    @AfterEach
    void restoreMasterData() {
        jdbc.update("""
                INSERT INTO item_supplier (item_id, supplier_id, unit_price, priority)
                SELECT i.id, s.id, 60000.00, 1 FROM item i, supplier s
                WHERE i.item_code = 'P-MTR' AND s.supplier_code = 'SUP-04'
                  AND NOT EXISTS (SELECT 1 FROM item_supplier x WHERE x.item_id = i.id AND x.supplier_id = s.id)
                """);
        jdbc.update("""
                UPDATE item SET default_supplier_id = (SELECT id FROM supplier WHERE supplier_code = 'SUP-03')
                WHERE item_code = 'P-PNL'
                """);
    }

    // ---------- 자동 발주 사전 검사와 재시작 (FR-MRP-05·06) ----------

    @Test
    void 단가나_기본_협력사가_없는_품목이_있으면_발주를_하나도_만들지_않고_FAILED다() throws Exception {
        createGoldenPlans();
        removeMotorPrice();
        removePanelDefaultSupplier();

        JsonNode run = runMrp();   // 계산이 실패해도 201

        assertThat(run.get("status").asText()).isEqualTo("FAILED");
        assertThat(run.get("lastError").asText())
                .contains("기본 협력사 또는 단가가 없는 품목")
                .contains("P-MTR")    // 단가 없음
                .contains("P-PNL");   // 기본 협력사 없음
        // 문제없는 품목(타이어, 볼트, 프레임, 가죽)의 발주도 만들어지지 않았다.
        assertThat(count("purchase_order")).isZero();
        assertThat(count("number_sequence WHERE seq_key LIKE 'PO-%'")).isZero();
        // 계산 결과는 남아 있다(무엇을 사려 했는지 볼 수 있다).
        assertThat(count("mrp_result")).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT last_error FROM mrp_run WHERE run_no = 'MRP-261201-001'", String.class))
                .contains("P-MTR", "P-PNL");
    }

    @Test
    void 문제_품목이_하나여도_그_코드만_남기고_전체를_막는다() throws Exception {
        createGoldenPlans();
        removeMotorPrice();

        JsonNode run = runMrp();

        assertThat(run.get("status").asText()).isEqualTo("FAILED");
        assertThat(run.get("lastError").asText()).isEqualTo("기본 협력사 또는 단가가 없는 품목: P-MTR");
        assertThat(count("purchase_order")).isZero();
    }

    @Test
    void 실패한_실행을_같은_runNo로_재시작하면_처음부터_다시_계산해_완료한다() throws Exception {
        createGoldenPlans();
        removeMotorPrice();
        JsonNode failed = runMrp();
        assertThat(failed.get("status").asText()).isEqualTo("FAILED");
        restoreMasterData();   // 원인을 고친다

        JsonNode restarted = restartMrp("MRP-261201-001");

        assertThat(restarted.get("runNo").asText()).isEqualTo("MRP-261201-001");
        assertThat(restarted.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(restarted.get("baseAt").asText()).isEqualTo("2026-12-01T06:00:00");
        assertThat(restarted.get("plannedOrderCount").asInt()).isEqualTo(6);
        assertThat(restarted.get("lastError").isNull()).isTrue();
        // mrp_run 행은 하나를 다시 썼고, 결과는 지우고 다시 만들어 7행 그대로다.
        assertThat(count("mrp_run")).isEqualTo(1);
        assertThat(count("mrp_result")).isEqualTo(7);
        assertThat(count("purchase_order")).isEqualTo(6);
        // 배치에는 재시도가 새 실행으로 등록됐다: 이 mrp_run 행(id)으로 잡 인스턴스 2개, 첫 번째는 FAILED.
        // (runNo는 다른 테스트도 같은 값을 쓰므로 행 id로 센다.)
        Long runId = jdbc.queryForObject("SELECT id FROM mrp_run WHERE run_no = 'MRP-261201-001'", Long.class);
        assertThat(jdbc.queryForList("""
                SELECT e.STATUS FROM BATCH_JOB_EXECUTION e
                JOIN BATCH_JOB_EXECUTION_PARAMS p ON p.JOB_EXECUTION_ID = e.JOB_EXECUTION_ID
                WHERE p.PARAMETER_NAME = 'runId' AND p.PARAMETER_VALUE = ?
                ORDER BY e.JOB_EXECUTION_ID
                """, String.class, String.valueOf(runId))).containsExactly("FAILED", "COMPLETED");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(DISTINCT e.JOB_INSTANCE_ID) FROM BATCH_JOB_EXECUTION e
                JOIN BATCH_JOB_EXECUTION_PARAMS p ON p.JOB_EXECUTION_ID = e.JOB_EXECUTION_ID
                WHERE p.PARAMETER_NAME = 'runId' AND p.PARAMETER_VALUE = ?
                """, Integer.class, String.valueOf(runId))).isEqualTo(2);

        Map<String, JsonNode> rows = results("MRP-261201-001");
        assertThat(rows.get("P-MTR").get("plannedQty").asInt()).isEqualTo(58);
    }

    @Test
    void 실패하지_않은_실행은_재시작할_수_없다() throws Exception {
        createGoldenPlans();
        runMrp();

        mvc.perform(post("/api/mrp/runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runNo\":\"MRP-261201-001\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    }

    @Test
    void 없는_runNo로_재시작하면_404다() throws Exception {
        mvc.perform(post("/api/mrp/runs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runNo\":\"MRP-999999-001\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- 동시 실행 (FR-MRP-01) ----------

    @Test
    void 이미_실행_중이면_409_MRP_RUNNING이다() throws Exception {
        insertRunningRun("MRP-261201-900");

        mvc.perform(post("/api/mrp/runs"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MRP_RUNNING"));

        assertThat(count("mrp_run")).isEqualTo(1);
    }

    @Test
    void 앱_시작_때_RUNNING으로_남은_실행을_FAILED로_바꾼다() throws Exception {
        insertRunningRun("MRP-261201-900");

        staleMrpRunCleaner.run(null);

        assertThat(jdbc.queryForObject("SELECT status FROM mrp_run WHERE run_no = 'MRP-261201-900'", String.class))
                .isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT last_error FROM mrp_run WHERE run_no = 'MRP-261201-900'", String.class))
                .contains("중단된 실행");
        // 정리된 뒤에는 다시 실행할 수 있다.
        assertThat(runMrp().get("status").asText()).isEqualTo("COMPLETED");
    }

    // ---------- 대상 계획 (FR-MRP-02) ----------

    @Test
    void 계획이_없으면_결과_없이_완료한다() throws Exception {
        JsonNode run = runMrp();

        assertThat(run.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(run.get("plannedOrderCount").asInt()).isZero();
        assertThat(results(run.get("runNo").asText())).isEmpty();
    }

    @Test
    void horizon_밖의_계획과_끝난_계획은_빼고_남은_수량만_본다() throws Exception {
        createPlan("DA1-STD", 10, "2026-12-03T22:00:00");   // PP-001: 10대 중 4대 생산됨 → 6대
        createPlan("DA1-STD", 7, "2026-12-04T06:00:00");    // PP-002: 기준 시각 + 72시간 = 12-04T06:00 (포함)
        createPlan("DA1-STD", 50, "2026-12-04T07:00:00");   // PP-003: horizon 밖
        createPlan("DA1-STD", 50, "2026-12-03T22:00:00");   // PP-004: 취소됨
        createPlan("DA1-STD", 50, "2026-12-03T22:00:00");   // PP-005: 완료됨
        jdbc.update("UPDATE production_plan SET produced_qty = 4, status = 'IN_PROGRESS' WHERE plan_no = 'PP-261201-001'");
        jdbc.update("UPDATE production_plan SET status = 'CANCELED' WHERE plan_no = 'PP-261201-004'");
        jdbc.update("UPDATE production_plan SET status = 'DONE', produced_qty = 50 WHERE plan_no = 'PP-261201-005'");

        Map<String, JsonNode> rows = results(runMrp().get("runNo").asText());

        // 6대 + 7대 = 13대분. 타이어 4개/대.
        assertThat(rows.get("P-TIR").get("grossReq").asInt()).isEqualTo(13 * 4);
        assertThat(rows.get("P-BLT").get("grossReq").asInt()).isEqualTo(13 * 60);
        assertThat(rows).doesNotContainKey("P-LEA");   // STD만 있으므로 가죽 소요는 없다
        // need_by는 가장 이른 납기(12-03T22:00) − 24시간
        assertThat(rows.get("P-TIR").get("needBy").asText()).isEqualTo("2026-12-02T22:00:00");
    }

    // ---------- 조회 (FR-MRP-07) ----------

    @Test
    void 실행_목록은_최근_것부터_나온다() throws Exception {
        runMrp();
        runMrp();

        mvc.perform(get("/api/mrp/runs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].runNo").value("MRP-261201-002"))
                .andExpect(jsonPath("$.content[1].runNo").value("MRP-261201-001"))
                .andExpect(jsonPath("$.content[0].durationMs").isNumber());
    }

    @Test
    void 없는_실행의_결과를_조회하면_404다() throws Exception {
        mvc.perform(get("/api/mrp/runs/MRP-999999-001/results"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- 도우미 ----------

    private void removeMotorPrice() {
        jdbc.update("DELETE FROM item_supplier WHERE item_id = (SELECT id FROM item WHERE item_code = 'P-MTR')");
    }

    private void removePanelDefaultSupplier() {
        jdbc.update("UPDATE item SET default_supplier_id = NULL WHERE item_code = 'P-PNL'");
    }

    private void insertRunningRun(String runNo) {
        jdbc.update("""
                INSERT INTO mrp_run (run_no, base_at, horizon_hours, status, started_at)
                VALUES (?, '2026-12-01 06:00:00', 72, 'RUNNING', NOW(3))
                """, runNo);
    }
}
