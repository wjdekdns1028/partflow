package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** FR-CLK-03: 시계가 00·06·12·18시 경계를 넘으면 clock API 처리 안에서 MRP를 동기로 돌린다. */
class ClockMrpTriggerTest extends MrpIntegrationTest {

    @Test
    void 경계를_넘으면_MRP를_돌리고_응답에_결과를_담는다() throws Exception {
        createGoldenPlans();

        tick("2026-12-01T12:00:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mrp.runNo").value("MRP-261201-001"))
                .andExpect(jsonPath("$.mrp.status").value("COMPLETED"));

        // 응답이 왔을 때는 이미 계산과 발주가 끝나 있다(동기 실행). 기준 시각은 이번 clock 호출의 시각이다.
        assertThat(jdbc.queryForObject("SELECT base_at FROM mrp_run WHERE run_no = 'MRP-261201-001'",
                LocalDateTime.class)).isEqualTo(LocalDateTime.of(2026, 12, 1, 12, 0));
        assertThat(count("mrp_result")).isEqualTo(7);
        assertThat(count("purchase_order")).isEqualTo(6);
    }

    @Test
    void 경계를_넘지_않으면_MRP를_돌리지_않는다() throws Exception {
        tick("2026-12-01T07:00:00").andExpect(status().isOk()).andExpect(jsonPath("$.mrp").doesNotExist());
        tick("2026-12-01T11:00:00").andExpect(status().isOk()).andExpect(jsonPath("$.mrp").doesNotExist());

        assertThat(count("mrp_run")).isZero();
    }

    @Test
    void 정각마다_보내면_6시간에_한_번만_돈다() throws Exception {
        for (int hour = 7; hour <= 18; hour++) {
            tick("2026-12-01T%02d:00:00".formatted(hour)).andExpect(status().isOk());
        }

        // 12시와 18시
        assertThat(jdbc.queryForList("SELECT DATE_FORMAT(base_at, '%H:%i') FROM mrp_run ORDER BY id", String.class))
                .containsExactly("12:00", "18:00");
    }

    @Test
    void 한_번에_경계를_여러_개_넘어도_한_번만_돈다() throws Exception {
        // 06:00 → 다음 날 09:00 : 12시, 18시, 00시, 06시 경계 네 개
        tick("2026-12-02T09:00:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mrp.runNo").value("MRP-261202-001"));

        assertThat(count("mrp_run")).isEqualTo(1);
    }

    @Test
    void 헤더가_업무_시계를_먼저_전진시켜도_경계_트리거를_놓치지_않는다() throws Exception {
        // 스텝 순서: 정각 작업(X-Sim-Time 12:00으로 계획 등록) → POST /api/sim/clock(12:00)
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/production-plans")
                        .header("X-Sim-Time", "2026-12-01T12:00:00")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"specCode\":\"DA1-STD\",\"qty\":10,\"dueAt\":\"2026-12-03T22:00:00\"}"))
                .andExpect(status().isCreated());

        tick("2026-12-01T12:00:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mrp.status").value("COMPLETED"));

        // 정각에 등록한 계획이 그 정각의 MRP에 들어갔다(딜러 주문이 MRP보다 앞선다).
        assertThat(count("mrp_result")).isGreaterThan(0);
    }

    @Test
    void 수동_실행과_겹치면_시계_쪽은_건너뛰고_200을_준다() throws Exception {
        jdbc.update("""
                INSERT INTO mrp_run (run_no, base_at, horizon_hours, status, started_at)
                VALUES ('MRP-261201-900', '2026-12-01 06:00:00', 72, 'RUNNING', NOW(3))
                """);

        tick("2026-12-01T12:00:00").andExpect(status().isOk()).andExpect(jsonPath("$.mrp").doesNotExist());

        assertThat(count("mrp_run")).isEqualTo(1);
    }

    @Test
    void MRP가_실패해도_시계_응답은_200이고_상태만_FAILED다() throws Exception {
        createGoldenPlans();
        jdbc.update("DELETE FROM item_supplier WHERE item_id = (SELECT id FROM item WHERE item_code = 'P-MTR')");
        try {
            tick("2026-12-01T12:00:00")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.mrp.runNo").value("MRP-261201-001"))
                    .andExpect(jsonPath("$.mrp.status").value("FAILED"));
        } finally {
            jdbc.update("""
                    INSERT INTO item_supplier (item_id, supplier_id, unit_price, priority)
                    SELECT i.id, s.id, 60000.00, 1 FROM item i, supplier s
                    WHERE i.item_code = 'P-MTR' AND s.supplier_code = 'SUP-04'
                    """);
        }
    }
}
