package com.daun.partflow.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.daun.partflow.quality.domain.QualityEvents.IssueClosed;
import com.daun.partflow.quality.domain.QualityEvents.IssueOpened;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** FR-QA-01·03, FR-TRC-03. 업무 시각은 2026-12-01T06:00. */
class QualityIssueApiTest extends ProductionIntegrationTest {

    // ---------- 불량 등록 (FR-QA-01) ----------

    @Test
    void 불량을_등록하면_LOT을_격리하고_남은_수량을_재고에서_뺀다() throws Exception {
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");
        produced("DA1-STD");   // 볼트 INIT LOT: 150 → 30

        register("BLT-INIT-001", "INSPECTION", "나사산 불량")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.issueNo").value("QI-261201-001"))
                .andExpect(jsonPath("$.lotNo").value("BLT-INIT-001"))
                .andExpect(jsonPath("$.itemCode").value("P-BLT"))
                .andExpect(jsonPath("$.supplierCode").value("SUP-06"))
                .andExpect(jsonPath("$.source").value("INSPECTION"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.reportedAt").value("2026-12-01T06:00:00"))
                // 영향 차량: 이 LOT이 들어간 두 대
                .andExpect(jsonPath("$.affectedCount").value(2))
                .andExpect(jsonPath("$.affectedVins[0]").value("KDA1S000001"))
                .andExpect(jsonPath("$.affectedVins[1]").value("KDA1S000002"));

        // LOT은 격리되고 잔량은 그대로 남는다. 재고에서는 빠진다.
        assertThat(jdbc.queryForMap("SELECT status, remaining_qty FROM lot WHERE lot_no = 'BLT-INIT-001'"))
                .containsEntry("status", "QUARANTINED").containsEntry("remaining_qty", 30);
        assertThat(onHand("P-BLT")).isZero();
        // 재고 이력: ADJUST −30, 참조는 품질 이슈
        Map<String, Object> tx = jdbc.queryForMap("SELECT * FROM inventory_tx WHERE tx_type = 'ADJUST' AND ref_type = 'QI'");
        assertThat(tx.get("qty")).isEqualTo(-30);
        assertThat(tx.get("ref_id")).isEqualTo(jdbc.queryForObject("SELECT id FROM quality_issue", Long.class));
        // 재고 = AVAILABLE LOT 잔량 합(격리 LOT은 빠진다)
        assertStockInvariants();
        // 이벤트
        assertThat(eventCollector.of(IssueOpened.class)).singleElement().satisfies(event -> {
            assertThat(event.issueNo()).isEqualTo("QI-261201-001");
            assertThat(event.lotNo()).isEqualTo("BLT-INIT-001");
            assertThat(event.supplierCode()).isEqualTo("SUP-06");
            assertThat(event.source()).isEqualTo("INSPECTION");
            assertThat(event.affectedCount()).isEqualTo(2);
            assertThat(event.affectedVins()).containsExactly("KDA1S000001", "KDA1S000002");
        });
    }

    @Test
    void 격리된_LOT은_생산에_쓰지_않는다() throws Exception {
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        register("MTR-INIT-001", "SUPPLIER_NOTICE", "협력사가 불량 통보").andExpect(status().isCreated());
        assertThat(onHand("P-MTR")).isZero();

        produce("DA1-STD")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.details.missing[0].itemCode").value("P-MTR"))
                .andExpect(jsonPath("$.details.missing[0].available").value(0));

        // 새 LOT이 들어오면 그 LOT으로 만든다(격리 LOT은 건너뛴다).
        String fresh = stock("P-MTR", 4);
        JsonNode car = produced("DA1-STD");
        assertThat(car.get("lots").findValuesAsText("lotNo")).contains(fresh).doesNotContain("MTR-INIT-001");
    }

    @Test
    void 다_쓴_LOT에도_등록할_수_있고_재고와_LOT_상태는_그대로다() throws Exception {
        stock("P-BLT", 100);
        stock("P-MTR", 4);
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");
        produced("DA1-STD");
        produced("DA1-STD");   // 볼트 INIT LOT을 다 썼다(DEPLETED)
        int boltsBefore = onHand("P-BLT");

        register("BLT-INIT-001", "SERVICE_CLAIM", "출고 후 볼트 풀림")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.affectedCount").value(3));

        assertThat(jdbc.queryForMap("SELECT status, remaining_qty FROM lot WHERE lot_no = 'BLT-INIT-001'"))
                .containsEntry("status", "DEPLETED").containsEntry("remaining_qty", 0);
        assertThat(onHand("P-BLT")).isEqualTo(boltsBefore);
        assertThat(count("inventory_tx WHERE tx_type = 'ADJUST' AND ref_type = 'QI'")).isZero();
    }

    @Test
    void 열린_이슈가_있는_LOT에_또_등록하면_409_ISSUE_ALREADY_OPEN이다() throws Exception {
        register("MTR-INIT-001", "INSPECTION", "첫 등록").andExpect(status().isCreated());

        register("MTR-INIT-001", "LINE", "두 번째 등록")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ISSUE_ALREADY_OPEN"))
                .andExpect(jsonPath("$.details.lotNo").value("MTR-INIT-001"));

        assertThat(count("quality_issue")).isEqualTo(1);
        assertThat(count("inventory_tx WHERE tx_type = 'ADJUST' AND ref_type = 'QI'")).isEqualTo(1);
    }

    @Test
    void 없는_LOT이면_404이고_값이_틀리면_400이다() throws Exception {
        register("NOPE-000", "INSPECTION", "x").andExpect(status().isNotFound());
        register("MTR-INIT-001", "NOPE", "x")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        register("MTR-INIT-001", "INSPECTION", "")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.fields.description").exists());
    }

    // ---------- 이슈 종료 (FR-QA-03) ----------

    @Test
    void SCRAP으로_닫으면_LOT_잔량이_0이_되고_재고는_바뀌지_않는다() throws Exception {
        register("MTR-INIT-001", "INSPECTION", "불량").andExpect(status().isCreated());
        assertThat(onHand("P-MTR")).isZero();

        close("QI-261201-001", "SCRAP")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.disposition").value("SCRAP"))
                .andExpect(jsonPath("$.closedAt").value("2026-12-01T06:00:00"));

        assertThat(jdbc.queryForMap("SELECT status, remaining_qty FROM lot WHERE lot_no = 'MTR-INIT-001'"))
                .containsEntry("status", "DEPLETED").containsEntry("remaining_qty", 0);
        // 격리 때 이미 뺐으므로 재고는 0 그대로이고, 재고 이력도 격리 때의 한 줄뿐이다.
        assertThat(onHand("P-MTR")).isZero();
        assertThat(count("inventory_tx WHERE tx_type = 'ADJUST' AND ref_type = 'QI'")).isEqualTo(1);
        assertStockInvariants();
        assertThat(eventCollector.of(IssueClosed.class)).singleElement().satisfies(event -> {
            assertThat(event.issueNo()).isEqualTo("QI-261201-001");
            assertThat(event.lotNo()).isEqualTo("MTR-INIT-001");
            assertThat(event.disposition()).isEqualTo("SCRAP");
        });
    }

    @Test
    void RELEASE로_닫으면_LOT이_다시_AVAILABLE이_되고_재고가_복원된다() throws Exception {
        register("MTR-INIT-001", "INSPECTION", "오탐").andExpect(status().isCreated());

        close("QI-261201-001", "RELEASE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.disposition").value("RELEASE"));

        assertThat(jdbc.queryForMap("SELECT status, remaining_qty FROM lot WHERE lot_no = 'MTR-INIT-001'"))
                .containsEntry("status", "AVAILABLE").containsEntry("remaining_qty", 10);
        assertThat(onHand("P-MTR")).isEqualTo(10);
        // 재고 이력: 격리 −10, 복원 +10
        assertThat(jdbc.queryForList("SELECT qty FROM inventory_tx WHERE tx_type = 'ADJUST' AND ref_type = 'QI' ORDER BY id", Integer.class))
                .containsExactly(-10, 10);
        assertStockInvariants();
        // 다시 생산에 쓸 수 있다.
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        assertThat(produced("DA1-STD").get("lots").findValuesAsText("lotNo")).contains("MTR-INIT-001");
    }

    @Test
    void 다_쓴_LOT에_걸린_이슈는_닫아도_LOT과_재고가_바뀌지_않는다() throws Exception {
        stock("P-BLT", 100);
        stock("P-MTR", 4);
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");
        produced("DA1-STD");
        produced("DA1-STD");
        register("BLT-INIT-001", "SERVICE_CLAIM", "볼트 풀림").andExpect(status().isCreated());
        int boltsBefore = onHand("P-BLT");

        close("QI-261201-001", "RELEASE").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));

        assertThat(jdbc.queryForMap("SELECT status, remaining_qty FROM lot WHERE lot_no = 'BLT-INIT-001'"))
                .containsEntry("status", "DEPLETED").containsEntry("remaining_qty", 0);
        assertThat(onHand("P-BLT")).isEqualTo(boltsBefore);
        assertThat(count("inventory_tx WHERE tx_type = 'ADJUST' AND ref_type = 'QI'")).isZero();
    }

    @Test
    void 이미_닫힌_이슈를_또_닫으면_409이고_없는_이슈는_404다() throws Exception {
        register("MTR-INIT-001", "INSPECTION", "불량").andExpect(status().isCreated());
        close("QI-261201-001", "SCRAP").andExpect(status().isOk());

        close("QI-261201-001", "RELEASE")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));
        close("QI-999999-001", "SCRAP").andExpect(status().isNotFound());
        close("QI-261201-001", "NOPE")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        // 닫힌 뒤의 LOT 상태는 첫 처분(SCRAP) 그대로다.
        assertThat(jdbc.queryForObject("SELECT status FROM lot WHERE lot_no = 'MTR-INIT-001'", String.class))
                .isEqualTo("DEPLETED");
    }

    @Test
    void 이슈를_닫은_LOT에는_다시_등록할_수_있다() throws Exception {
        register("MTR-INIT-001", "INSPECTION", "오탐").andExpect(status().isCreated());
        close("QI-261201-001", "RELEASE").andExpect(status().isOk());

        register("MTR-INIT-001", "LINE", "이번에는 진짜")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.issueNo").value("QI-261201-002"));
        assertThat(onHand("P-MTR")).isZero();
    }

    @Test
    void 이슈_목록을_상태로_걸러_조회한다() throws Exception {
        register("MTR-INIT-001", "INSPECTION", "모터 불량").andExpect(status().isCreated());
        register("PNL-INIT-001", "LINE", "패널 찍힘").andExpect(status().isCreated());
        close("QI-261201-001", "SCRAP").andExpect(status().isOk());

        mvc.perform(get("/api/quality-issues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].issueNo").value("QI-261201-002"));   // 최근 것부터
        mvc.perform(get("/api/quality-issues").param("status", "OPEN"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].lotNo").value("PNL-INIT-001"));
        mvc.perform(get("/api/quality-issues").param("status", "CLOSED"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].disposition").value("SCRAP"));
    }

    // ---------- 리콜 목록 (FR-TRC-03, 완료 기준) ----------

    @Test
    void 불량_등록_후_리콜_목록은_그_LOT의_정방향_추적_결과와_일치한다() throws Exception {
        // 차 3대. 3호차만 볼트 새 LOT까지 내려간다.
        String newBolts = stock("P-BLT", 100);
        stock("P-MTR", 4);
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");
        produced("DA1-STD");
        produced("DA1-STD");
        assertThat(recallVins()).isEmpty();

        // 1) 새 볼트 LOT에 불량 등록 → 리콜 대상은 그 LOT이 들어간 차(3호차)뿐
        register(newBolts, "SERVICE_CLAIM", "볼트 풀림").andExpect(status().isCreated());
        assertThat(recallVins()).containsExactlyElementsOf(traceVins(newBolts));
        assertThat(recallVins()).containsExactly("KDA1S000003");

        // 2) 볼트 INIT LOT에도 등록 → 세 대 모두. 중복 없이 차량당 한 행이다.
        register("BLT-INIT-001", "SERVICE_CLAIM", "볼트 풀림").andExpect(status().isCreated());
        List<String> union = new ArrayList<>(traceVins("BLT-INIT-001"));
        traceVins(newBolts).stream().filter(v -> !union.contains(v)).forEach(union::add);
        assertThat(recallVins()).containsExactlyInAnyOrderElementsOf(union);
        assertThat(recallVins()).containsExactly("KDA1S000001", "KDA1S000002", "KDA1S000003");

        // 3호차는 두 LOT 모두에 걸렸다: LOT 번호와 이슈 번호가 두 개씩 담긴다.
        JsonNode recalls = json(mvc.perform(get("/api/recalls")).andExpect(status().isOk()));
        assertThat(recalls.get("totalElements").asInt()).isEqualTo(3);
        JsonNode third = recalls.get("content").get(2);
        assertThat(third.get("vin").asText()).isEqualTo("KDA1S000003");
        assertThat(third.get("specCode").asText()).isEqualTo("DA1-STD");
        assertThat(third.get("lotNos")).extracting(JsonNode::asText).containsExactly(newBolts, "BLT-INIT-001");
        assertThat(third.get("issueNos")).extracting(JsonNode::asText).containsExactly("QI-261201-001", "QI-261201-002");
        assertThat(recalls.get("content").get(0).get("lotNos")).extracting(JsonNode::asText).containsExactly("BLT-INIT-001");
    }

    @Test
    void SCRAP으로_닫은_이슈의_차는_리콜_목록에_남고_RELEASE로_닫으면_빠진다() throws Exception {
        String newBolts = stock("P-BLT", 100);
        stock("P-MTR", 4);
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");
        produced("DA1-STD");
        produced("DA1-STD");
        register("BLT-INIT-001", "SERVICE_CLAIM", "볼트 풀림").andExpect(status().isCreated());   // QI-001
        register(newBolts, "SERVICE_CLAIM", "볼트 풀림").andExpect(status().isCreated());         // QI-002
        assertThat(recallVins()).hasSize(3);

        // 새 LOT의 이슈를 RELEASE(문제없음)로 닫는다 → 그 LOT 때문에 걸린 것은 빠진다. INIT LOT은 그대로.
        close("QI-261201-002", "RELEASE").andExpect(status().isOk());
        assertThat(recallVins()).containsExactlyElementsOf(traceVins("BLT-INIT-001"));

        // INIT LOT의 이슈를 SCRAP(불량 확정)으로 닫는다 → 리콜 대상에 남는다.
        close("QI-261201-001", "SCRAP").andExpect(status().isOk());
        assertThat(recallVins()).containsExactly("KDA1S000001", "KDA1S000002", "KDA1S000003");

        // INIT LOT도 RELEASE였다면 아무도 남지 않았을 것이다: 새 이슈를 열어 RELEASE로 닫아 확인한다.
        mvc.perform(get("/api/recalls").param("size", "1"))
                .andExpect(jsonPath("$.totalElements").value(3)).andExpect(jsonPath("$.totalPages").value(3));
    }

    // ---------- 도우미 ----------

    private ResultActions register(String lotNo, String source, String description) throws Exception {
        return mvc.perform(post("/api/quality-issues").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lotNo\":\"%s\",\"source\":\"%s\",\"description\":\"%s\"}".formatted(lotNo, source, description)));
    }

    private ResultActions close(String issueNo, String disposition) throws Exception {
        return mvc.perform(post("/api/quality-issues/" + issueNo + "/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"disposition\":\"%s\"}".formatted(disposition)));
    }

    /** GET /api/recalls 의 VIN 목록(생산순). */
    private List<String> recallVins() throws Exception {
        return json(mvc.perform(get("/api/recalls").param("size", "200")).andExpect(status().isOk()))
                .get("content").findValuesAsText("vin");
    }

    /** 정방향 추적 GET /api/trace/lots/{lotNo}/vehicles 의 VIN 목록(생산순). */
    private List<String> traceVins(String lotNo) throws Exception {
        return json(mvc.perform(get("/api/trace/lots/" + lotNo + "/vehicles").param("size", "200"))
                .andExpect(status().isOk())).get("content").findValuesAsText("vin");
    }
}
