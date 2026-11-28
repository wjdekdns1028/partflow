package com.daun.partflow.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * FR-TRC-01·02. 바탕: 볼트 새 LOT 100개와 모터 새 LOT 4개를 입고한 뒤 STD 3대를 만든다.
 * 3호차는 볼트와 모터가 INIT LOT과 새 LOT에 걸친다.
 */
class TraceApiTest extends ProductionIntegrationTest {

    String newBolts;
    String newMotors;
    JsonNode thirdCar;

    @BeforeEach
    void threeCars() throws Exception {
        newBolts = stock("P-BLT", 100);
        newMotors = stock("P-MTR", 4);
        plan("DA1-STD", 10, "2026-12-03T22:00:00");
        produced("DA1-STD");
        produced("DA1-STD");
        thirdCar = produced("DA1-STD");
    }

    // ---------- 정방향 (FR-TRC-01) ----------

    @Test
    void 정방향_추적은_LOT이_들어간_차량과_투입_수량을_생산순으로_준다() throws Exception {
        // 볼트 INIT LOT(150개): 1호차 60, 2호차 60, 3호차 30
        JsonNode page = json(mvc.perform(get("/api/trace/lots/BLT-INIT-001/vehicles")).andExpect(status().isOk()));

        assertThat(page.get("totalElements").asInt()).isEqualTo(3);
        assertThat(page.get("content")).extracting(v -> v.get("vin").asText(), v -> v.get("specCode").asText(),
                        v -> v.get("qty").asInt())
                .containsExactly(
                        tuple("KDA1S000001", "DA1-STD", 60),
                        tuple("KDA1S000002", "DA1-STD", 60),
                        tuple("KDA1S000003", "DA1-STD", 30));
        assertThat(page.get("content").get(0).get("producedAt").asText()).isEqualTo("2026-12-01T06:00:00");
    }

    @Test
    void 나중에_들어온_LOT은_그_LOT까지_내려간_차만_나온다() throws Exception {
        mvc.perform(get("/api/trace/lots/" + newBolts + "/vehicles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].vin").value("KDA1S000003"))
                .andExpect(jsonPath("$.content[0].qty").value(30));
    }

    @Test
    void 아직_쓰이지_않은_LOT의_정방향_추적은_빈_목록이다() throws Exception {
        mvc.perform(get("/api/trace/lots/LEA-INIT-001/vehicles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void 정방향_추적은_페이징된다() throws Exception {
        mvc.perform(get("/api/trace/lots/BLT-INIT-001/vehicles").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].vin").value("KDA1S000003"));
    }

    // ---------- 역방향 (FR-TRC-02) ----------

    @Test
    void 역방향_추적은_차에_들어간_품목_LOT_협력사_입고일_수량을_준다() throws Exception {
        JsonNode lots = json(mvc.perform(get("/api/trace/vehicles/KDA1S000003/lots")).andExpect(status().isOk()));

        assertThat(lots).extracting(l -> l.get("itemCode").asText(), l -> l.get("lotNo").asText(),
                        l -> l.get("supplierCode").asText(), l -> l.get("qty").asInt())
                .containsExactly(
                        tuple("P-BLT", "BLT-INIT-001", "SUP-06", 30),
                        tuple("P-BLT", newBolts, "SUP-06", 30),
                        tuple("P-FAB", "FAB-INIT-001", "SUP-02", 2),
                        tuple("P-FRM", "FRM-INIT-001", "SUP-01", 2),
                        tuple("P-MTR", "MTR-INIT-001", "SUP-04", 2),
                        tuple("P-MTR", newMotors, "SUP-04", 2),
                        tuple("P-PNL", "PNL-INIT-001", "SUP-03", 4),
                        tuple("P-TIR", "TIR-INIT-001", "SUP-05", 4));
        assertThat(lots.get(0).get("itemName").asText()).isEqualTo("볼트 M8");
        assertThat(lots.get(0).get("receivedAt").asText()).isEqualTo("2026-12-01T00:00:00");   // INIT LOT
        assertThat(lots.get(1).get("receivedAt").asText()).isEqualTo("2026-12-01T06:00:00");   // 새 LOT
    }

    @Test
    void 역방향_추적_결과는_생산_응답의_LOT_목록과_같다() throws Exception {
        JsonNode lots = json(mvc.perform(get("/api/trace/vehicles/KDA1S000003/lots")).andExpect(status().isOk()));

        assertThat(lots).extracting(l -> l.get("itemCode").asText(), l -> l.get("lotNo").asText(), l -> l.get("qty").asInt())
                .containsExactlyElementsOf(java.util.stream.StreamSupport.stream(thirdCar.get("lots").spliterator(), false)
                        .map(l -> tuple(l.get("itemCode").asText(), l.get("lotNo").asText(), l.get("qty").asInt()))
                        .toList());
    }

    @Test
    void 없는_LOT이나_차량이면_404다() throws Exception {
        mvc.perform(get("/api/trace/lots/NOPE-000/vehicles"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/trace/vehicles/KDA1S999999/lots"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
