package com.daun.partflow.master;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** FR-BOM-01 품목 등록·수정·비활성화. */
class ItemApiTest extends IntegrationTest {

    private static final String NEW_PART = """
            {"itemCode":"P-WPR","shortCode":"WPR","name":"와이퍼","itemType":"PART","procurementType":"BUY",
             "leadTimeHours":8,"safetyStock":4,"lotSize":2,"defaultSupplierCode":"SUP-04"}
            """;

    @Test
    void 품목_목록은_코드순으로_페이징된다() throws Exception {
        mvc.perform(get("/api/items").param("size", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(10))
                .andExpect(jsonPath("$.size").value(3))
                .andExpect(jsonPath("$.content[0].itemCode").value("A-DOOR"))
                .andExpect(jsonPath("$.content[0].lowLevelCode").value(1));
    }

    @Test
    void 페이지_크기는_최대_200이다() throws Exception {
        mvc.perform(get("/api/items").param("size", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(200));
    }

    @Test
    void 품목을_등록한다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content(NEW_PART))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.itemCode").value("P-WPR"))
                .andExpect(jsonPath("$.defaultSupplierCode").value("SUP-04"))
                .andExpect(jsonPath("$.lowLevelCode").value(0))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void BUY_품목을_등록하면_재고_0인_inventory_행이_함께_생긴다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content(NEW_PART))
                .andExpect(status().isCreated());
        flush();

        assertThat(jdbc.queryForObject("""
                SELECT inv.on_hand_qty FROM inventory inv JOIN item i ON i.id = inv.item_id
                WHERE i.item_code = 'P-WPR'
                """, Integer.class)).isZero();
    }

    @Test
    void 유형과_접두사가_다르면_400이다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_PART.replace("P-WPR", "A-WPR")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.itemCode").exists());
    }

    @Test
    void 필수_값이_없으면_400과_필드_목록을_준다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemCode\":\"P-X\",\"lotSize\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.name").exists())
                .andExpect(jsonPath("$.details.fields.lotSize").exists());
    }

    @Test
    void 이미_있는_품목코드면_409_DUPLICATE_CODE다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_PART.replace("P-WPR", "P-MTR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CODE"))
                .andExpect(jsonPath("$.details.field").value("itemCode"))
                .andExpect(jsonPath("$.details.value").value("P-MTR"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM item", Integer.class)).isEqualTo(10);
    }

    @Test
    void 비활성화한_품목의_코드도_다시_쓸_수_없다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content(NEW_PART))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/items/P-WPR")).andExpect(status().isNoContent());

        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content(NEW_PART))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CODE"));
    }

    @Test
    void 없는_협력사를_지정하면_404다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_PART.replace("SUP-04", "SUP-99")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void 품목을_수정한다() throws Exception {
        mvc.perform(put("/api/items/P-MTR").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"윈도 모터 2세대","leadTimeHours":20,"safetyStock":10,"lotSize":2,
                                 "defaultSupplierCode":"SUP-04"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("윈도 모터 2세대"))
                .andExpect(jsonPath("$.leadTimeHours").value(20))
                .andExpect(jsonPath("$.itemCode").value("P-MTR"));
    }

    @Test
    void 없는_품목을_수정하면_404다() throws Exception {
        mvc.perform(put("/api/items/P-NONE").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"leadTimeHours\":1,\"safetyStock\":0,\"lotSize\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void BOM에_없는_품목은_비활성화된다() throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content(NEW_PART))
                .andExpect(status().isCreated());

        mvc.perform(delete("/api/items/P-WPR")).andExpect(status().isNoContent());
        flush();

        assertThat(jdbc.queryForObject("SELECT active FROM item WHERE item_code = 'P-WPR'", Boolean.class)).isFalse();
    }

    @Test
    void BOM에_쓰이는_품목은_비활성화할_수_없다() throws Exception {
        mvc.perform(delete("/api/items/P-BLT"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_IN_USE"));

        mvc.perform(delete("/api/items/V-DA1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_IN_USE"));
    }
}
