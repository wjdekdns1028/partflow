package com.daun.partflow.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** 생산계획 등록·조회(FR-SIM-10이 부르는 API). 시드의 업무 시각은 2026-12-01T06:00. */
class ProductionPlanApiTest extends IntegrationTest {

    @Test
    void 계획을_등록하면_OPEN_상태와_PP_번호가_붙는다() throws Exception {
        create("DA1-STD", 10, "2026-12-03T22:00:00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planNo").value("PP-261201-001"))
                .andExpect(jsonPath("$.specCode").value("DA1-STD"))
                .andExpect(jsonPath("$.qty").value(10))
                .andExpect(jsonPath("$.producedQty").value(0))
                .andExpect(jsonPath("$.dueAt").value("2026-12-03T22:00:00"))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void 같은_날의_번호는_001부터_하나씩_올라간다() throws Exception {
        create("DA1-STD", 10, "2026-12-03T22:00:00").andExpect(jsonPath("$.planNo").value("PP-261201-001"));
        create("DA1-PRM", 5, "2026-12-03T22:00:00").andExpect(jsonPath("$.planNo").value("PP-261201-002"));
        create("DA1-STD", 3, "2026-12-04T22:00:00").andExpect(jsonPath("$.planNo").value("PP-261201-003"));
    }

    @Test
    void 번호의_날짜는_업무_시각_기준이다() throws Exception {
        mvc.perform(post("/api/production-plans").header("X-Sim-Time", "2026-12-02T00:00:00")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"specCode\":\"DA1-STD\",\"qty\":9,\"dueAt\":\"2026-12-04T22:00:00\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.planNo").value("PP-261202-001"));
    }

    @Test
    void 없는_사양이면_404다() throws Exception {
        create("DA1-NONE", 1, "2026-12-03T22:00:00")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // 실패한 등록은 번호를 쓰지 않는다(같은 트랜잭션이라 함께 롤백).
        create("DA1-STD", 1, "2026-12-03T22:00:00").andExpect(jsonPath("$.planNo").value("PP-261201-001"));
    }

    @Test
    void 수량이_1보다_작거나_납기가_없으면_400이다() throws Exception {
        mvc.perform(post("/api/production-plans").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"specCode\":\"DA1-STD\",\"qty\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.qty").exists())
                .andExpect(jsonPath("$.details.fields.dueAt").exists());
    }

    @Test
    void 계획_목록을_상태로_걸러_납기순으로_조회한다() throws Exception {
        create("DA1-PRM", 5, "2026-12-04T22:00:00");
        create("DA1-STD", 10, "2026-12-03T22:00:00");
        flush();
        jdbc.update("UPDATE production_plan SET status = 'DONE' WHERE plan_no = 'PP-261201-001'");

        mvc.perform(get("/api/production-plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].planNo").value("PP-261201-002"));

        mvc.perform(get("/api/production-plans").param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].specCode").value("DA1-STD"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM production_plan", Integer.class)).isEqualTo(2);
    }

    private ResultActions create(String specCode, int qty, String dueAt) throws Exception {
        return mvc.perform(post("/api/production-plans").contentType(MediaType.APPLICATION_JSON)
                .content("{\"specCode\":\"%s\",\"qty\":%d,\"dueAt\":\"%s\"}".formatted(specCode, qty, dueAt)));
    }
}
