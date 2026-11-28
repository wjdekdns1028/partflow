package com.daun.partflow.clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.support.CommittingIntegrationTest;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** FR-CLK-01·02·04: 시계 API와 X-Sim-Time 필터. 시드의 업무 시각은 2026-12-01T06:00. */
class ClockApiTest extends CommittingIntegrationTest {

    @Autowired
    BusinessClock businessClock;

    @Test
    void 시계를_보내면_업무_시각과_배속이_바뀐다() throws Exception {
        tick("2026-12-01T07:00:00", 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.simTime").value("2026-12-01T07:00:00"))
                .andExpect(jsonPath("$.speed").value(5))
                .andExpect(jsonPath("$.mrp").doesNotExist());

        assertThat(businessClock.now()).isEqualTo(LocalDateTime.of(2026, 12, 1, 7, 0));
        assertThat(jdbc.queryForObject("SELECT speed FROM business_clock WHERE id = 1", Integer.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT last_clock_at FROM business_clock WHERE id = 1", LocalDateTime.class))
                .isEqualTo(LocalDateTime.of(2026, 12, 1, 7, 0));
    }

    @Test
    void 현재보다_이른_시각을_보내면_400_CLOCK_BACKWARD다() throws Exception {
        tick("2026-12-01T08:00:00", 1).andExpect(status().isOk());

        tick("2026-12-01T07:00:00", 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CLOCK_BACKWARD"));

        assertThat(businessClock.now()).isEqualTo(LocalDateTime.of(2026, 12, 1, 8, 0));
    }

    @Test
    void 같은_시각을_다시_보내는_것은_된다() throws Exception {
        // 배속이 바뀌면 시뮬레이터가 같은 시각으로 한 번 더 보낸다(FR-SIM-02).
        tick("2026-12-01T06:00:00", 20).andExpect(status().isOk()).andExpect(jsonPath("$.speed").value(20));
    }

    @Test
    void 시각이_없으면_400이다() throws Exception {
        mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON).content("{\"speed\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.simTime").exists());
    }

    @Test
    void X_Sim_Time_헤더가_더_늦으면_업무_시계가_전진한다() throws Exception {
        mvc.perform(get("/api/suppliers").header("X-Sim-Time", "2026-12-01T06:45:00")).andExpect(status().isOk());

        assertThat(businessClock.now()).isEqualTo(LocalDateTime.of(2026, 12, 1, 6, 45));
        // 헤더는 직전 clock 호출 시각을 바꾸지 않는다(MRP 경계 판정에 쓰는 값).
        assertThat(jdbc.queryForObject("SELECT last_clock_at FROM business_clock WHERE id = 1", LocalDateTime.class))
                .isEqualTo(LocalDateTime.of(2026, 12, 1, 6, 0));
    }

    @Test
    void X_Sim_Time_헤더가_현재보다_이르면_무시한다() throws Exception {
        tick("2026-12-01T09:00:00", 1).andExpect(status().isOk());

        mvc.perform(get("/api/suppliers").header("X-Sim-Time", "2026-12-01T08:15:00")).andExpect(status().isOk());

        assertThat(businessClock.now()).isEqualTo(LocalDateTime.of(2026, 12, 1, 9, 0));
    }

    @Test
    void X_Sim_Time_헤더_형식이_틀리면_400이다() throws Exception {
        mvc.perform(get("/api/suppliers").header("X-Sim-Time", "2026/12/01 09:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.X-Sim-Time").exists());

        assertThat(businessClock.now()).isEqualTo(LocalDateTime.of(2026, 12, 1, 6, 0));
    }

    @Test
    void 헤더가_시계를_먼저_전진시킨_뒤_같은_정각의_clock_호출은_되돌리기가_아니다() throws Exception {
        // 스텝 순서: 정각 작업(헤더 12:00) → POST /api/sim/clock(12:00)
        mvc.perform(get("/api/suppliers").header("X-Sim-Time", "2026-12-01T12:00:00")).andExpect(status().isOk());

        tick("2026-12-01T12:00:00", 1).andExpect(status().isOk());
    }

    private ResultActions tick(String simTime, int speed) throws Exception {
        return mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON)
                .content("{\"simTime\":\"%s\",\"speed\":%d}".formatted(simTime, speed)));
    }
}
