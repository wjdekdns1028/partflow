package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** partflow.mrp.enabled=false(BASELINE 모드): 시계가 경계를 넘어도 MRP를 돌리지 않는다. */
@TestPropertySource(properties = "partflow.mrp.enabled=false")
class MrpDisabledTest extends MrpIntegrationTest {

    @Test
    void 시계_트리거를_하지_않는다() throws Exception {
        createGoldenPlans();

        tick("2026-12-01T12:00:00").andExpect(status().isOk()).andExpect(jsonPath("$.mrp").doesNotExist());

        assertThat(count("mrp_run")).isZero();
        assertThat(count("purchase_order")).isZero();
    }
}
