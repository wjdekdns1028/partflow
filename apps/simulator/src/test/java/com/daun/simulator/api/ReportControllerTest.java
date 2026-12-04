package com.daun.simulator.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.kpi.KpiPoint;
import com.daun.simulator.kpi.KpiReport;
import com.daun.simulator.support.FakePartflowApi;
import com.daun.simulator.support.TestProps;
import com.fasterxml.jackson.databind.ObjectMapper;

/** FR-KPI-10, 10a: 현재 실행의 KPI와, 저장된 기준 리포트와의 비교. 부품다있소는 가짜다. */
@SpringBootTest(properties = {"spring.config.name=simulator", "sim.reset-on-start=false", "sim.loop-enabled=false",
        "sim.speed=1"})
@AutoConfigureMockMvc
class ReportControllerTest {

    @TestConfiguration
    static class FakeApiConfig {
        @Bean
        @Primary
        FakePartflowApi fakePartflowApi() {
            return new FakePartflowApi();
        }
    }

    /** 07:00과 08:00 두 점만 있는 기준 리포트를 임시 폴더에 둔다. */
    @DynamicPropertySource
    static void reportDir(DynamicPropertyRegistry registry) throws IOException {
        Path dir = Files.createTempDirectory("sim-report");
        LocalDateTime start = TestProps.START;
        KpiReport report = new KpiReport("BASELINE", "BASELINE", 1.1, 42, start, start.plusHours(2), "2026-12-04",
                "abc1234", TestProps.measure().economics(), point(start.plusHours(2), 70_000_000L, 500_000_000L, 9),
                List.of(point(start.plusHours(1), 32_000_000L, 400_000_000L, 0),
                        point(start.plusHours(2), 70_000_000L, 500_000_000L, 9)));
        new ObjectMapper().findAndRegisterModules().writeValue(dir.resolve("BASELINE-42.json").toFile(), report);
        registry.add("sim.report.dir", dir::toString);
    }

    static KpiPoint point(LocalDateTime at, long revenue, long inventory, int recall) {
        return new KpiPoint(at, 2, 0, revenue, 9_000_000L, 0.0, 0.0, 0, 0, 0, null, inventory, 0, recall, 1, 0, 100,
                0, 0, 8_999_900L);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    SimEngine engine;

    @BeforeEach
    void twoSteps() {
        engine.reset();
        assertThat(engine.step()).isTrue();
        assertThat(engine.step()).isTrue();     // 08:00
    }

    @Test
    void 현재_실행의_누적_KPI를_준다() throws Exception {
        mvc.perform(get("/sim/report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("PARTFLOW"))
                .andExpect(jsonPath("$.label").value("PARTFLOW"))
                .andExpect(jsonPath("$.seed").value(42))
                .andExpect(jsonPath("$.simTime").value("2026-12-01T08:00:00"))
                .andExpect(jsonPath("$.kpi.revenue").isNumber());
        mvc.perform(get("/sim/report").param("mode", "BASELINE"))
                .andExpect(status().isNotFound());
    }

    @Test
    void 같은_시드_같은_시각의_기준_리포트와_차이를_준다() throws Exception {
        // 가짜 부품다있소는 차를 만들지 않고 재고도 없다: PARTFLOW 쪽은 매출 0, 재고 0, 리콜 0
        mvc.perform(get("/sim/report/compare").param("at", "2026-12-01T08:40:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.at").value("2026-12-01T08:00:00"))
                .andExpect(jsonPath("$.seed").value(42))
                .andExpect(jsonPath("$.baseline.generatedAt").value("2026-12-04"))
                .andExpect(jsonPath("$.baseline.commit").value("abc1234"))
                .andExpect(jsonPath("$.baseline.orderFactor").value(1.1))
                .andExpect(jsonPath("$.diff.length()").value(5))
                .andExpect(jsonPath("$.diff[0].metric").value("revenue"))
                .andExpect(jsonPath("$.diff[0].baseline").value(70_000_000.0))
                .andExpect(jsonPath("$.diff[0].partflow").value(0.0))
                .andExpect(jsonPath("$.diff[0].diff").value(-70_000_000.0))
                .andExpect(jsonPath("$.diff[0].better").value("BASELINE"))
                .andExpect(jsonPath("$.diff[1].metric").value("lineStopHours"))
                .andExpect(jsonPath("$.diff[1].better").value("SAME"))
                .andExpect(jsonPath("$.diff[2].metric").value("avgInventoryValue"))
                .andExpect(jsonPath("$.diff[2].better").value("PARTFLOW"))
                .andExpect(jsonPath("$.diff[3].metric").value("recallCount"))
                .andExpect(jsonPath("$.diff[3].diff").value(-9.0))
                .andExpect(jsonPath("$.diff[3].better").value("PARTFLOW"))
                .andExpect(jsonPath("$.diff[4].metric").value("profit"));
    }

    @Test
    void 기준_리포트의_끝_시각을_넘으면_409다() throws Exception {
        mvc.perform(get("/sim/report/compare").param("at", "2026-12-01T09:00:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_RANGE_EXCEEDED"));
    }

    @Test
    void 아직_기록이_없는_시각이면_400이다() throws Exception {
        mvc.perform(get("/sim/report/compare").param("at", "2026-12-01T06:00:00"))
                .andExpect(status().isBadRequest());
    }
}

/** 동봉한 리포트도, 폴더의 리포트도 없는 시드. */
@SpringBootTest(properties = {"spring.config.name=simulator", "sim.reset-on-start=false", "sim.loop-enabled=false",
        "sim.random-seed=7"})
@AutoConfigureMockMvc
class ReportWithoutBaselineTest {

    @Autowired
    MockMvc mvc;

    @Test
    void 같은_시드의_기준_리포트가_없으면_404다() throws Exception {
        mvc.perform(get("/sim/report/compare").param("at", "2026-12-01T08:00:00"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BASELINE_REPORT_NOT_FOUND"));
    }
}

@SpringBootTest(properties = {"spring.config.name=simulator", "sim.reset-on-start=false", "sim.loop-enabled=false",
        "sim.mode=BASELINE"})
@AutoConfigureMockMvc
class ReportInBaselineModeTest {

    @Autowired
    MockMvc mvc;

    @Test
    void BASELINE_모드에서는_비교할_수_없다() throws Exception {
        mvc.perform(get("/sim/report/compare").param("at", "2026-12-01T08:00:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_PARTFLOW_MODE"));
    }
}
