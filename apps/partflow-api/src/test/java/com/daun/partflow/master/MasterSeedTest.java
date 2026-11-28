package com.daun.partflow.master;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.support.IntegrationTest;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** V2 시드(요구사항 3.3)가 그대로 들어갔는지 확인한다. */
class MasterSeedTest extends IntegrationTest {

    @Autowired
    BusinessClock businessClock;

    @Test
    void 시드_건수가_요구사항과_같다() {
        assertThat(count("supplier")).isEqualTo(6);
        assertThat(count("item")).isEqualTo(10);
        assertThat(count("item_supplier")).isEqualTo(7);
        assertThat(count("spec")).isEqualTo(2);
        assertThat(count("spec_option")).isEqualTo(2);
        assertThat(count("bom")).isEqualTo(11);
        assertThat(count("inventory")).isEqualTo(7);
        assertThat(count("lot")).isEqualTo(7);
        assertThat(count("inventory_tx")).isEqualTo(7);
    }

    @Test
    void 초기재고는_INIT_LOT_잔량_합과_같다() {
        Integer mismatched = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM inventory inv
                WHERE inv.on_hand_qty <> (SELECT COALESCE(SUM(l.remaining_qty), 0) FROM lot l
                                          WHERE l.item_id = inv.item_id AND l.status = 'AVAILABLE')
                """, Integer.class);
        assertThat(mismatched).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT on_hand_qty FROM inventory inv JOIN item i ON i.id = inv.item_id WHERE i.item_code = 'P-BLT'",
                Integer.class)).isEqualTo(150);
        assertThat(jdbc.queryForObject("SELECT lot_no FROM lot l JOIN item i ON i.id = l.item_id WHERE i.item_code = 'P-MTR'",
                String.class)).isEqualTo("MTR-INIT-001");
    }

    @Test
    void 업무_시계의_초기값은_2026_12_01_06시다() {
        assertThat(businessClock.now()).isEqualTo(LocalDateTime.of(2026, 12, 1, 6, 0));
        assertThat(jdbc.queryForObject("SELECT status FROM line_status WHERE id = 1", String.class)).isEqualTo("RUNNING");
    }

    @Test
    void 협력사_목록을_조회한다() throws Exception {
        mvc.perform(get("/api/suppliers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.content[3].supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.content[3].name").value("동아전장"))
                .andExpect(jsonPath("$.content[3].status").value("ACTIVE"));
    }

    @Test
    void 사양_목록에_옵션이_담긴다() throws Exception {
        mvc.perform(get("/api/specs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].specCode").value("DA1-PRM"))
                .andExpect(jsonPath("$.content[0].fgItemCode").value("V-DA1"))
                .andExpect(jsonPath("$.content[0].options[0]").value("LEATHER"))
                .andExpect(jsonPath("$.content[1].specCode").value("DA1-STD"))
                .andExpect(jsonPath("$.content[1].options[0]").value("FABRIC"));
    }

    @Test
    void API_문서가_열린다() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
