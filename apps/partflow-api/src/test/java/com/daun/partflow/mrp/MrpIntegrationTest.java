package com.daun.partflow.mrp;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.support.CommittingIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** MRP 통합 테스트의 공통 도우미. 모두 실제 API를 부른다. */
abstract class MrpIntegrationTest extends CommittingIntegrationTest {

    @Autowired
    protected ObjectMapper objectMapper;

    /** 요구사항 9.2의 계획: DA1-STD 10대, DA1-PRM 5대, 둘 다 납기 2026-12-03T22:00. */
    protected void createGoldenPlans() throws Exception {
        createPlan("DA1-STD", 10, "2026-12-03T22:00:00");
        createPlan("DA1-PRM", 5, "2026-12-03T22:00:00");
    }

    protected void createPlan(String specCode, int qty, String dueAt) throws Exception {
        mvc.perform(post("/api/production-plans").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"specCode\":\"%s\",\"qty\":%d,\"dueAt\":\"%s\"}".formatted(specCode, qty, dueAt)))
                .andExpect(status().isCreated());
    }

    /** POST /api/mrp/runs (새 실행). 201을 확인하고 응답 본문을 돌려준다. */
    protected JsonNode runMrp() throws Exception {
        return json(mvc.perform(post("/api/mrp/runs")).andExpect(status().isCreated()));
    }

    protected JsonNode restartMrp(String runNo) throws Exception {
        return json(mvc.perform(post("/api/mrp/runs").contentType(MediaType.APPLICATION_JSON)
                .content("{\"runNo\":\"%s\"}".formatted(runNo))).andExpect(status().isCreated()));
    }

    /** GET /api/mrp/runs/{runNo}/results 를 품목코드 → 행으로. 순서는 응답 순서(LLC, 품목코드)를 유지한다. */
    protected Map<String, JsonNode> results(String runNo) throws Exception {
        JsonNode page = json(mvc.perform(get("/api/mrp/runs/" + runNo + "/results")).andExpect(status().isOk()));
        Map<String, JsonNode> byCode = new LinkedHashMap<>();
        page.get("content").forEach(row -> byCode.put(row.get("itemCode").asText(), row));
        return byCode;
    }

    protected ResultActions tick(String simTime) throws Exception {
        return mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON)
                .content("{\"simTime\":\"%s\",\"speed\":1}".formatted(simTime)));
    }

    protected JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    protected int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
