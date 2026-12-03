package com.daun.partflow.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.daun.partflow.support.IntegrationTest;

/** local 프로필이 아니면 초기화 API가 없다. */
class AdminResetProfileTest extends IntegrationTest {

    @Test
    void local_프로필이_아니면_초기화_API는_404() throws Exception {
        mvc.perform(post("/api/admin/reset")).andExpect(status().isNotFound());
    }
}
