package com.daun.partflow.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import com.daun.partflow.production.ProductionIntegrationTest;

/**
 * POST /api/admin/reset (요구사항 3.3, 7.1). local 프로필에서만 있는 API다.
 * 다른 테스트와 같은 DB를 쓰므로 로컬 시드(db/local, 초기재고 48대분)는 읽지 않게 한다.
 */
@ActiveProfiles("local")
@TestPropertySource(properties = "spring.flyway.locations=classpath:db/migration")
class AdminResetApiTest extends ProductionIntegrationTest {

    @Test
    void 초기화하면_업무_데이터가_지워지고_재고와_시계와_라인이_시드_상태로_돌아간다() throws Exception {
        int items = count("item");
        int boms = count("bom");
        // 시계, 발주·입고, 생산, 라인 정지, 불량, 통보까지 일으킨다.
        mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON)
                .content("{\"simTime\":\"2026-12-01T12:00:00\",\"speed\":5}")).andExpect(status().isOk());
        stock("P-MTR", 8);
        plan("DA1-STD", 3, "2026-12-02T18:00:00");
        produced(null);
        produced(null);
        produce(null).andExpect(status().isConflict());
        mvc.perform(post("/api/quality-issues").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lotNo\":\"MTR-INIT-001\",\"source\":\"INSPECTION\",\"description\":\"소음\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/suppliers/SUP-04/notices").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"HALT\",\"fromAt\":\"2026-12-01T12:00:00\"}")).andExpect(status().isCreated());
        assertThat(lineStatus()).isEqualTo("STOPPED");

        mvc.perform(post("/api/admin/reset")).andExpect(status().isNoContent());

        for (String table : new String[] {"production_plan", "mrp_run", "mrp_result", "purchase_order", "delivery",
                "goods_receipt", "vehicle", "lot_consumption", "quality_issue", "service_claim", "supplier_notice",
                "interface_outbox", "interface_log", "number_sequence"}) {
            assertThat(count(table)).as(table).isZero();
        }
        // 재고는 INIT LOT 7개만, 수량은 시드 값
        assertThat(count("lot")).isEqualTo(7);
        assertThat(count("lot WHERE status <> 'AVAILABLE' OR remaining_qty <> received_qty")).isZero();
        assertThat(count("inventory_tx")).isEqualTo(7);
        assertThat(onHand("P-MTR")).isEqualTo(10);
        assertThat(onHand("P-BLT")).isEqualTo(150);
        assertStockInvariants();
        // 라인, 협력사, 시계
        assertThat(lineStatus()).isEqualTo("RUNNING");
        assertThat(count("supplier WHERE status <> 'ACTIVE'")).isZero();
        assertThat(jdbc.queryForObject("SELECT CONCAT(sim_time, ' ', speed, ' ', last_clock_at) FROM business_clock",
                String.class)).isEqualTo("2026-12-01 06:00:00 0 2026-12-01 06:00:00");
        // 마스터는 그대로
        assertThat(count("item")).isEqualTo(items);
        assertThat(count("bom")).isEqualTo(boms);
        assertThat(count("supplier")).isEqualTo(6);

        // 초기화 뒤에는 번호가 처음부터 다시 나온다.
        assertThat(plan("DA1-STD", 1, "2026-12-02T18:00:00")).isEqualTo("PP-261201-001");
    }
}
