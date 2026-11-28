package com.daun.partflow.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** 재고·LOT 조회와, BUY 품목 등록 시 재고 행 생성(FR-BOM-01). */
class InventoryApiTest extends IntegrationTest {

    @Test
    void 재고_목록은_품목코드순이다() throws Exception {
        mvc.perform(get("/api/inventory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(7))
                .andExpect(jsonPath("$.content[0].itemCode").value("P-BLT"))
                .andExpect(jsonPath("$.content[0].itemName").value("볼트 M8"))
                .andExpect(jsonPath("$.content[0].onHandQty").value(150))
                .andExpect(jsonPath("$.content[4].itemCode").value("P-MTR"))
                .andExpect(jsonPath("$.content[4].onHandQty").value(10));
    }

    @Test
    void BUY_품목을_등록하면_재고_0인_행이_함께_생긴다() throws Exception {
        registerItem("P-WPR", "PART", "BUY");
        flush();

        assertThat(jdbc.queryForObject("""
                SELECT inv.on_hand_qty FROM inventory inv JOIN item i ON i.id = inv.item_id
                WHERE i.item_code = 'P-WPR'
                """, Integer.class)).isZero();
        mvc.perform(get("/api/inventory").param("size", "50"))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.content[?(@.itemCode == 'P-WPR')].onHandQty").value(0));
    }

    @Test
    void MAKE_품목을_등록하면_재고_행이_생기지_않는다() throws Exception {
        registerItem("A-NEW", "ASSY", "MAKE");
        flush();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM inventory inv JOIN item i ON i.id = inv.item_id WHERE i.item_code = 'A-NEW'
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory", Integer.class)).isEqualTo(7);
    }

    @Test
    void 품목_등록이_실패하면_재고_행도_생기지_않는다() throws Exception {
        // 접두사 오류로 등록 실패
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content("""
                {"itemCode":"A-BAD","shortCode":"T","name":"잘못된 코드","itemType":"PART","procurementType":"BUY",
                 "leadTimeHours":1,"safetyStock":0,"lotSize":1}
                """)).andExpect(status().isBadRequest());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory", Integer.class)).isEqualTo(7);
    }

    @Test
    void LOT_목록을_품목과_상태로_걸러_조회한다() throws Exception {
        mvc.perform(get("/api/lots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(7));

        mvc.perform(get("/api/lots").param("itemCode", "P-MTR"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].lotNo").value("MTR-INIT-001"))
                .andExpect(jsonPath("$.content[0].supplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.content[0].receivedQty").value(10))
                .andExpect(jsonPath("$.content[0].remainingQty").value(10))
                .andExpect(jsonPath("$.content[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.content[0].receivedAt").value("2026-12-01T00:00:00"));

        mvc.perform(get("/api/lots").param("status", "DEPLETED"))
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/lots").param("itemCode", "P-NONE")).andExpect(status().isNotFound());
        mvc.perform(get("/api/lots").param("status", "NOPE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private void registerItem(String itemCode, String itemType, String procurementType) throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemCode":"%s","shortCode":"T","name":"테스트 품목","itemType":"%s",
                                 "procurementType":"%s","leadTimeHours":1,"safetyStock":0,"lotSize":1}
                                """.formatted(itemCode, itemType, procurementType)))
                .andExpect(status().isCreated());
    }
}
