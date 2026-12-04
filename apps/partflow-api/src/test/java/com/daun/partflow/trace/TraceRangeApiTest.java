package com.daun.partflow.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;

/** FR-KPI-02: 기간에 생산된 차 가운데 그 품목이 들어간 차. LOT은 보지 않는다. */
class TraceRangeApiTest extends ProductionIntegrationTest {

    @Test
    void 기간에_생산됐고_그_품목이_들어간_차를_생산순으로_준다() throws Exception {
        stock("P-BLT", 100);
        stock("P-MTR", 4);
        plan("DA1-STD", 2, "2026-12-03T22:00:00");
        plan("DA1-PRM", 1, "2026-12-03T22:00:00");
        String first = produced("DA1-STD").get("vin").asText();         // 06:00
        clock("2026-12-01T10:00:00");
        String second = produced("DA1-STD").get("vin").asText();        // 10:00
        clock("2026-12-01T14:00:00");
        String premium = produced("DA1-PRM").get("vin").asText();       // 14:00

        // 모터는 두 사양 모두 쓴다. 10:00~14:00이면 2호차와 PRM(경계 포함)
        JsonNode motors = json(mvc.perform(get("/api/trace/items/P-MTR/vehicles")
                .param("from", "2026-12-01T10:00:00").param("to", "2026-12-01T14:00:00")).andExpect(status().isOk()));
        assertThat(motors.get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(motors.get("count").asInt()).isEqualTo(2);
        assertThat(motors.get("vins")).extracting(JsonNode::asText).containsExactly(second, premium);

        // 가죽은 PRM만 쓴다
        JsonNode leather = json(mvc.perform(get("/api/trace/items/P-LEA/vehicles")
                .param("from", "2026-12-01T00:00:00").param("to", "2026-12-02T00:00:00")).andExpect(status().isOk()));
        assertThat(leather.get("vins")).extracting(JsonNode::asText).containsExactly(premium);
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void 기간에_차가_없으면_0건이다() throws Exception {
        mvc.perform(get("/api/trace/items/P-MTR/vehicles")
                        .param("from", "2026-12-01T00:00:00").param("to", "2026-12-02T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.vins.length()").value(0));
    }

    @Test
    void 없는_품목은_404_기간이_거꾸로면_400이다() throws Exception {
        mvc.perform(get("/api/trace/items/P-NONE/vehicles")
                        .param("from", "2026-12-01T00:00:00").param("to", "2026-12-02T00:00:00"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/trace/items/P-MTR/vehicles")
                        .param("from", "2026-12-02T00:00:00").param("to", "2026-12-01T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private void clock(String simTime) throws Exception {
        mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON)
                .content("{\"simTime\":\"%s\",\"speed\":1}".formatted(simTime))).andExpect(status().isOk());
    }
}
