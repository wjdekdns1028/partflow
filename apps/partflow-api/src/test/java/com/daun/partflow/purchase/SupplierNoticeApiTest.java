package com.daun.partflow.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.purchase.domain.SupplierNoticeEvent;
import com.daun.partflow.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/** FR-SUP-01: 협력사 통보(HALT·DELAY·RESUME). */
@RecordApplicationEvents
class SupplierNoticeApiTest extends IntegrationTest {

    @Autowired
    ApplicationEvents applicationEvents;

    @Test
    void HALT_통보를_받으면_협력사가_HALTED가_된다() throws Exception {
        notice("SUP-04", "HALT", "2026-12-02T12:00:00", "2026-12-03T12:00:00", "설비 고장")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.noticeId").isNumber())
                .andExpect(jsonPath("$.supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.type").value("HALT"))
                .andExpect(jsonPath("$.fromAt").value("2026-12-02T12:00:00"))
                .andExpect(jsonPath("$.toAt").value("2026-12-03T12:00:00"))
                .andExpect(jsonPath("$.message").value("설비 고장"))
                .andExpect(jsonPath("$.supplierStatus").value("HALTED"));

        mvc.perform(get("/api/suppliers"))
                .andExpect(jsonPath("$.content[3].supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.content[3].status").value("HALTED"))
                .andExpect(jsonPath("$.content[0].status").value("ACTIVE"));   // 다른 협력사는 그대로
        assertThat(applicationEvents.stream(SupplierNoticeEvent.class)).singleElement().satisfies(event -> {
            assertThat(event.supplierCode()).isEqualTo("SUP-04");
            assertThat(event.type()).isEqualTo("HALT");
        });
        flush();
        assertThat(jdbc.queryForMap("SELECT notice_type, message FROM supplier_notice"))
                .containsEntry("notice_type", "HALT").containsEntry("message", "설비 고장");
    }

    @Test
    void RESUME_통보를_받으면_다시_ACTIVE가_된다() throws Exception {
        notice("SUP-04", "HALT", "2026-12-02T12:00:00", "2026-12-03T12:00:00", null).andExpect(status().isCreated());

        notice("SUP-04", "RESUME", "2026-12-03T12:00:00", null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.toAt").doesNotExist())
                .andExpect(jsonPath("$.supplierStatus").value("ACTIVE"));

        flush();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM supplier_notice", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM supplier WHERE supplier_code = 'SUP-04'", String.class))
                .isEqualTo("ACTIVE");
    }

    @Test
    void DELAY_통보는_상태를_바꾸지_않고_기록만_한다() throws Exception {
        notice("SUP-04", "DELAY", "2026-12-02T12:00:00", "2026-12-02T18:00:00", "물류 지연")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplierStatus").value("ACTIVE"));

        // 중단 중인 협력사의 DELAY도 상태를 바꾸지 않는다.
        notice("SUP-05", "HALT", "2026-12-02T12:00:00", null, null).andExpect(status().isCreated());
        notice("SUP-05", "DELAY", "2026-12-02T13:00:00", null, null)
                .andExpect(jsonPath("$.supplierStatus").value("HALTED"));

        flush();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM supplier_notice", Integer.class)).isEqualTo(3);
    }

    @Test
    void 중단_중인_협력사에도_발주는_평소처럼_된다() throws Exception {
        // 부품다있소는 협력사 상태를 보지 않고 발주한다. 지연은 생산 중단으로 드러난다.
        notice("SUP-04", "HALT", "2026-12-02T12:00:00", null, null).andExpect(status().isCreated());

        mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemCode\":\"P-MTR\",\"qty\":10,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplierCode").value("SUP-04"));
    }

    @Test
    void 종료가_시작보다_이르면_400이고_없는_협력사는_404다() throws Exception {
        notice("SUP-04", "HALT", "2026-12-03T12:00:00", "2026-12-02T12:00:00", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.toAt").exists());
        notice("SUP-99", "HALT", "2026-12-02T12:00:00", null, null).andExpect(status().isNotFound());
        notice("SUP-04", "NOPE", "2026-12-02T12:00:00", null, null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/suppliers/SUP-04/notices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"HALT\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.fields.fromAt").exists());

        flush();
        assertThat(jdbc.queryForObject("SELECT status FROM supplier WHERE supplier_code = 'SUP-04'", String.class))
                .isEqualTo("ACTIVE");
    }

    private ResultActions notice(String supplierCode, String type, String fromAt, String toAt, String message)
            throws Exception {
        String to = toAt == null ? "" : ",\"toAt\":\"" + toAt + "\"";
        String msg = message == null ? "" : ",\"message\":\"" + message + "\"";
        return mvc.perform(post("/api/suppliers/" + supplierCode + "/notices").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"%s\",\"fromAt\":\"%s\"%s%s}".formatted(type, fromAt, to, msg)));
    }
}
