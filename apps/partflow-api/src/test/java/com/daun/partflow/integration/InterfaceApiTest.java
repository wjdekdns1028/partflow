package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.integration.application.OutboxRelay;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** FR-ERP-05: 수동 재처리, Outbox 현황, 요약. */
@TestPropertySource(properties = {
        "partflow.erp.timeout-ms=300",
        "partflow.erp.retry.base-ms=5",
        "partflow.erp.retry.max-ms=40"})
class InterfaceApiTest extends ErpIntegrationTest {

    @Autowired
    OutboxRelay relay;

    @Test
    void FAILED_전표를_수동_재처리하면_RETRY가_되고_다음_실행에서_SENT가_된다() throws Exception {
        long id = failedOutbox();
        assertThat(mockErp.documentCount()).isZero();

        mvc.perform(post("/api/interfaces/outbox/" + id + "/retry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("RETRY"))
                .andExpect(jsonPath("$.retryCount").value(0));

        mockErp.noFaults();   // ERP가 회복됐다
        relay.runOnce();

        assertThat(outboxStatus(id)).isEqualTo("SENT");
        assertThat(mockErp.documentCount()).isEqualTo(1);
        // 로그: 자동 5번(500) + 재처리 뒤 1번(201)
        assertThat(jdbc.queryForList("SELECT http_status FROM interface_log WHERE outbox_id = ? ORDER BY id", Integer.class, id))
                .containsExactly(500, 500, 500, 500, 500, 201);
    }

    @Test
    void 재처리한_뒤에도_실패가_이어지면_다시_다섯_번_보내고_FAILED가_된다() throws Exception {
        long id = failedOutbox();
        mvc.perform(post("/api/interfaces/outbox/" + id + "/retry")).andExpect(status().isOk());

        for (int i = 0; i < 5; i++) {   // ERP는 여전히 500
            relay.runOnce();
            Thread.sleep(60);
        }

        assertThat(outboxStatus(id)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT retry_count FROM interface_outbox WHERE id = ?", Integer.class, id)).isEqualTo(5);
        assertThat(count("interface_log WHERE outbox_id = " + id)).isEqualTo(10);
    }

    @Test
    void FAILED가_아닌_전표는_재처리할_수_없고_없는_id는_404다() throws Exception {
        long id = sentOrder("P-MTR", 58);   // PENDING
        mvc.perform(post("/api/interfaces/outbox/" + id + "/retry"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));

        relay.runOnce();                     // SENT
        mvc.perform(post("/api/interfaces/outbox/" + id + "/retry"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE"));
        mvc.perform(post("/api/interfaces/outbox/999999/retry"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(outboxStatus(id)).isEqualTo("SENT");
    }

    @Test
    void Outbox_현황을_상태로_걸러_최근_것부터_조회한다() throws Exception {
        long failed = failedOutbox();
        mockErp.noFaults();
        long sent = sentOrder("P-TIR", 4);
        relay.runOnce();
        long pending = sentOrder("P-PNL", 4);

        mvc.perform(get("/api/interfaces/outbox"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(pending))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].eventType").value("PURCHASE_ORDER"));
        mvc.perform(get("/api/interfaces/outbox").param("status", "FAILED"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(failed))
                .andExpect(jsonPath("$.content[0].retryCount").value(5))
                .andExpect(jsonPath("$.content[0].lastError").value("HTTP 500"));
        mvc.perform(get("/api/interfaces/outbox").param("status", "SENT"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(sent))
                .andExpect(jsonPath("$.content[0].sentAt").exists());
        mvc.perform(get("/api/interfaces/outbox").param("status", "NOPE"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void 요약은_상태별과_유형별_건수를_준다() throws Exception {
        mockErp.noFaults();
        sentOrder("P-MTR", 58);
        stock("P-TIR", 4);                    // 구매오더 + 매입전표
        relay.runOnce();                      // 3건 SENT
        sentOrder("P-PNL", 4);                // 1건 PENDING

        mvc.perform(get("/api/interfaces/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.byStatus.SENT").value(3))
                .andExpect(jsonPath("$.byStatus.PENDING").value(1))
                .andExpect(jsonPath("$.byStatus.FAILED").value(0))
                .andExpect(jsonPath("$.byStatus.RETRY").value(0))
                .andExpect(jsonPath("$.byType[?(@.eventType == 'GOODS_RECEIPT' && @.status == 'SENT')].count").value(1))
                .andExpect(jsonPath("$.byType[?(@.eventType == 'PURCHASE_ORDER' && @.status == 'SENT')].count").value(2))
                .andExpect(jsonPath("$.byType[?(@.eventType == 'PURCHASE_ORDER' && @.status == 'PENDING')].count").value(1));
    }

    /** ERP가 계속 500을 줘서 다섯 번 실패하고 FAILED가 된 전표. ERP는 여전히 500인 상태로 돌려준다. */
    private long failedOutbox() throws Exception {
        long id = sentOrder("P-MTR", 58);
        mockErp.faults(1.0, "ERROR_500", 0, 1);
        for (int i = 0; i < 5; i++) {
            relay.runOnce();
            Thread.sleep(60);
        }
        assertThat(outboxStatus(id)).isEqualTo("FAILED");
        return id;
    }
}
