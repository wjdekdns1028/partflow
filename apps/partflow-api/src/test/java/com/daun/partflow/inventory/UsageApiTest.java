package com.daun.partflow.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;

/** FR-KPI-01: 기간 사용량 = 품목별 inventory_tx ISSUE 합계. */
class UsageApiTest extends ProductionIntegrationTest {

    @Test
    void 기간_안에_출고된_수량을_품목별로_더한다() throws Exception {
        plan("DA1-STD", 5, "2026-12-03T22:00:00");
        produced("DA1-STD");                // 06:00
        clock("2026-12-01T09:00:00");
        produced("DA1-STD");                // 09:00

        JsonNode usage = json(mvc.perform(get("/api/inventory/usage")
                .param("from", "2026-12-01T06:00:00").param("to", "2026-12-02T06:00:00")).andExpect(status().isOk()));

        // STD 한 대: 볼트 60, 직물 2, 프레임 2, 모터 4, 패널 4, 타이어 4 (시드 BOM)
        assertThat(usage).extracting(u -> u.get("itemCode").asText(), u -> u.get("qty").asInt())
                .contains(tuple("P-BLT", 120), tuple("P-MTR", 8), tuple("P-TIR", 8));
        assertThat(usage).extracting(u -> u.get("itemCode").asText()).doesNotContain("P-LEA");
    }

    @Test
    void 기간은_from_이상_to_미만이다() throws Exception {
        plan("DA1-STD", 5, "2026-12-03T22:00:00");
        produced("DA1-STD");                // 06:00
        clock("2026-12-01T09:00:00");
        produced("DA1-STD");                // 09:00

        mvc.perform(get("/api/inventory/usage").param("from", "2026-12-01T06:00:00").param("to", "2026-12-01T09:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.itemCode == 'P-MTR')].qty").value(4));
        mvc.perform(get("/api/inventory/usage").param("from", "2026-12-01T09:00:00").param("to", "2026-12-01T10:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.itemCode == 'P-MTR')].qty").value(4));
    }

    @Test
    void 출고가_없으면_빈_목록이다() throws Exception {
        mvc.perform(get("/api/inventory/usage").param("from", "2026-12-01T00:00:00").param("to", "2026-12-08T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void from이_to보다_늦거나_같으면_400이다() throws Exception {
        mvc.perform(get("/api/inventory/usage").param("from", "2026-12-02T00:00:00").param("to", "2026-12-02T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private void clock(String simTime) throws Exception {
        mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON)
                .content("{\"simTime\":\"%s\",\"speed\":1}".formatted(simTime))).andExpect(status().isOk());
    }
}
