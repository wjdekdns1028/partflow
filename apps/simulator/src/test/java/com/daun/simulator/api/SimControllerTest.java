package com.daun.simulator.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.daun.simulator.support.FakePartflowApi;

/** 제어 API(5.5). 부품다있소는 가짜로 바꿨다. */
@SpringBootTest(properties = {"spring.config.name=simulator", "sim.reset-on-start=false", "sim.loop-enabled=false"})
@AutoConfigureMockMvc
class SimControllerTest {

    @TestConfiguration
    static class FakeApiConfig {
        @Bean
        @Primary
        FakePartflowApi fakePartflowApi() {
            return new FakePartflowApi();
        }
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    FakePartflowApi api;

    @BeforeEach
    void up() {
        api.down = false;
    }

    @Test
    void 초기화하면_시작_시각과_정지_상태를_돌려준다() throws Exception {
        mvc.perform(post("/sim/reset"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.simTime").value("2026-12-01T06:00:00"))
                .andExpect(jsonPath("$.speed").value("0"))
                .andExpect(jsonPath("$.initialized").value(true))
                .andExpect(jsonPath("$.lineStatus.status").value("RUNNING"))
                .andExpect(jsonPath("$.errorCount").value(0))
                .andExpect(jsonPath("$.stats.vehiclesProduced").value(0))
                .andExpect(jsonPath("$.stats.lineStops").value(0))
                .andExpect(jsonPath("$.suppliers.length()").value(6))
                .andExpect(jsonPath("$.suppliers[3].code").value("SUP-04"))
                .andExpect(jsonPath("$.suppliers[3].halted").value(false));
    }

    @Test
    void 배속을_바꾸면_상태에_반영된다() throws Exception {
        mvc.perform(post("/sim/reset"));

        mvc.perform(put("/sim/speed").contentType(MediaType.APPLICATION_JSON).content("{\"speed\": 5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.speed").value("5"));
        mvc.perform(get("/sim/state")).andExpect(jsonPath("$.speed").value("5"));
    }

    @Test
    void 허용하지_않는_배속은_400이다() throws Exception {
        mvc.perform(post("/sim/reset"));

        for (String body : new String[] {"{\"speed\": 3}", "{\"speed\": \"MAX\"}", "{}"}) {
            mvc.perform(put("/sim/speed").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void 초기화에_실패한_상태에서_배속을_바꾸면_409이고_상태는_이유를_알려준다() throws Exception {
        api.down = true;
        mvc.perform(post("/sim/reset"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.initialized").value(false))
                .andExpect(jsonPath("$.lineStatus").isEmpty())
                .andExpect(jsonPath("$.stoppedReason").isNotEmpty());

        mvc.perform(put("/sim/speed").contentType(MediaType.APPLICATION_JSON).content("{\"speed\": 1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_INITIALIZED"));
    }

    @Test
    void 사건을_수동으로_발생시킨다() throws Exception {
        mvc.perform(post("/sim/reset"));

        mvc.perform(post("/sim/events").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"SUPPLIER_HALT\", \"supplierCode\": \"SUP-04\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("SUPPLIER_HALT"))
                .andExpect(jsonPath("$.supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.simTime").value("2026-12-01T06:00:00"));
        mvc.perform(get("/sim/state"))
                .andExpect(jsonPath("$.suppliers[3].halted").value(true))
                .andExpect(jsonPath("$.suppliers[3].haltedUntil").value("2026-12-02T06:00:00"))
                .andExpect(jsonPath("$.stats.supplierHalts").value(1));
    }

    @Test
    void 모르는_사건은_400이다() throws Exception {
        mvc.perform(post("/sim/reset"));

        mvc.perform(post("/sim/events").contentType(MediaType.APPLICATION_JSON).content("{\"type\": \"X\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/sim/events").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"HIDDEN_DEFECT\", \"supplierCode\": \"SUP-99\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void CORS는_3D_월드_출처에만_연다() throws Exception {
        mvc.perform(options("/sim/speed").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(options("/sim/speed").header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isForbidden());
    }
}
