package com.daun.partflow.bom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.bom.application.BomService;
import com.daun.partflow.support.IntegrationTest;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** FR-BOM-02·03·07: BOM 등록 검증, 순환 금지, LLC 재계산. */
class BomApiTest extends IntegrationTest {

    @Autowired
    BomService bomService;

    // ---------- FR-BOM-07 LLC ----------

    @Test
    void 시드의_LLC는_FR_BOM_07과_같다() {
        assertThat(lowLevelCodes()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "V-DA1", 0,
                "A-SEAT", 1, "A-DOOR", 1, "P-TIR", 1,
                "P-FRM", 2, "P-FAB", 2, "P-LEA", 2, "P-PNL", 2, "P-MTR", 2, "P-BLT", 2));
    }

    @Test
    void LLC를_지우고_다시_계산해도_FR_BOM_07과_같다() {
        // 시드 SQL에 적어 둔 값이 아니라, 계산기가 BOM에서 직접 구한 값을 확인한다.
        jdbc.update("UPDATE item SET low_level_code = 99");

        bomService.recalculateLowLevelCodes();
        flush();

        assertThat(lowLevelCodes()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "V-DA1", 0,
                "A-SEAT", 1, "A-DOOR", 1, "P-TIR", 1,
                "P-FRM", 2, "P-FAB", 2, "P-LEA", 2, "P-PNL", 2, "P-MTR", 2, "P-BLT", 2));
    }

    @Test
    void BOM을_등록하면_같은_트랜잭션에서_LLC가_바뀐다() throws Exception {
        createItem("P-WPR", "PART");
        assertThat(lowLevelCodes()).containsEntry("P-WPR", 0);

        postBom("A-DOOR", "P-WPR", 2, null, "2026-01-01")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.parentItemCode").value("A-DOOR"))
                .andExpect(jsonPath("$.childItemCode").value("P-WPR"))
                .andExpect(jsonPath("$.validTo").value("9999-12-31"));

        assertThat(lowLevelCodes()).containsEntry("P-WPR", 2);
    }

    @Test
    void BOM을_삭제하면_LLC가_다시_계산된다() throws Exception {
        // P-BLT는 V-DA1 바로 아래(1)와 A-SEAT·A-DOOR 아래(2)에 있다. 아래쪽 두 줄을 지우면 1이 된다.
        mvc.perform(delete("/api/boms/" + bomId("A-SEAT", "P-BLT"))).andExpect(status().isNoContent());
        mvc.perform(delete("/api/boms/" + bomId("A-DOOR", "P-BLT"))).andExpect(status().isNoContent());
        assertThat(lowLevelCodes()).containsEntry("P-BLT", 1);

        mvc.perform(delete("/api/boms/" + bomId("V-DA1", "P-TIR"))).andExpect(status().isNoContent());
        assertThat(lowLevelCodes()).containsEntry("P-TIR", 0);
    }

    // ---------- FR-BOM-03 순환·깊이 ----------

    @Test
    void 하위_부품_아래에_완성차를_넣으면_순환이라_400이다() throws Exception {
        // V-DA1 → A-SEAT → P-FRM 이 있는데 P-FRM → V-DA1 을 등록
        postBom("P-FRM", "V-DA1", 1, null, "2026-01-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BOM_CYCLE"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM bom", Integer.class)).isEqualTo(11);
    }

    @Test
    void 직접_거꾸로_등록해도_순환이라_400이다() throws Exception {
        postBom("A-SEAT", "V-DA1", 1, null, "2026-01-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BOM_CYCLE"));
    }

    @Test
    void 부모와_자식이_같으면_400이다() throws Exception {
        postBom("A-SEAT", "A-SEAT", 1, null, "2026-01-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BOM_CYCLE"));
    }

    @Test
    void 유효기간이_지난_BOM으로도_순환은_막는다() throws Exception {
        // 기준일에 따라 순환이 생겼다 없어졌다 하지 않도록, 기간과 관계없이 모든 연결로 판단한다.
        postBom("P-FRM", "V-DA1", 1, null, "2030-01-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BOM_CYCLE"));
    }

    @Test
    void 깊이_10까지는_등록되고_11이_되면_400이다() throws Exception {
        // V-DA1(0) → A-SEAT(1) 아래로 A-D2(2) … A-D10(10) 을 한 줄로 잇는다.
        String parent = "A-SEAT";
        for (int level = 2; level <= 10; level++) {
            String child = "A-D" + level;
            createItem(child, "ASSY");
            postBom(parent, child, 1, null, "2026-01-01").andExpect(status().isCreated());
            parent = child;
        }
        assertThat(lowLevelCodes()).containsEntry("A-D10", 10);

        createItem("A-D11", "ASSY");
        postBom("A-D10", "A-D11", 1, null, "2026-01-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BOM_TOO_DEEP"));
    }

    // ---------- FR-BOM-02 등록 검증 ----------

    @Test
    void 같은_부모_자식_옵션의_기간이_겹치면_409다() throws Exception {
        // 시드: V-DA1 → P-TIR, 2026-01-01 ~ 9999-12-31
        postBom("V-DA1", "P-TIR", 4, null, "2026-06-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOM_OVERLAP"));
    }

    @Test
    void 옵션이_다르면_같은_기간에도_등록된다() throws Exception {
        postBom("V-DA1", "P-TIR", 4, "SPORT", "2026-06-01").andExpect(status().isCreated());
    }

    @Test
    void 기존_BOM의_종료일을_당기면_그_뒤_기간으로_등록된다() throws Exception {
        Long tire = bomId("V-DA1", "P-TIR");

        mvc.perform(put("/api/boms/" + tire).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qtyPer\":4,\"validTo\":\"2027-01-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validTo").value("2027-01-01"));

        // 종료일과 시작일이 같으면 겹치지 않는다: [2026-01-01, 2027-01-01) 과 [2027-01-01, …)
        postBom("V-DA1", "P-TIR", 5, null, "2027-01-01").andExpect(status().isCreated());
        // 하루라도 겹치면 409
        postBom("V-DA1", "P-TIR", 5, null, "2026-12-31").andExpect(status().isConflict());
    }

    @Test
    void 자식이_비활성_품목이면_409_ITEM_INACTIVE다() throws Exception {
        createItem("P-WPR", "PART");
        mvc.perform(delete("/api/items/P-WPR")).andExpect(status().isNoContent());

        postBom("A-DOOR", "P-WPR", 1, null, "2026-01-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_INACTIVE"))
                .andExpect(jsonPath("$.details.itemCode").value("P-WPR"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM bom", Integer.class)).isEqualTo(11);
    }

    @Test
    void 부모가_비활성_품목이면_409_ITEM_INACTIVE다() throws Exception {
        createItem("A-OLD", "ASSY");
        mvc.perform(delete("/api/items/A-OLD")).andExpect(status().isNoContent());

        postBom("A-OLD", "P-TIR", 1, null, "2026-01-01")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_INACTIVE"))
                .andExpect(jsonPath("$.details.itemCode").value("A-OLD"));
    }

    @Test
    void 수량이_1보다_작으면_400이다() throws Exception {
        postBom("V-DA1", "P-TIR", 0, "SPORT", "2026-01-01")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.qtyPer").exists());
    }

    @Test
    void 종료일이_시작일보다_앞이면_400이다() throws Exception {
        mvc.perform(post("/api/boms").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"parentItemCode":"V-DA1","childItemCode":"P-TIR","qtyPer":4,"optionCode":"SPORT",
                                 "validFrom":"2026-06-01","validTo":"2026-01-01"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void 없는_품목으로_등록하면_404다() throws Exception {
        postBom("V-DA1", "P-NONE", 1, null, "2026-01-01")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- 수정·삭제 ----------

    @Test
    void 수량과_종료일을_수정한다() throws Exception {
        mvc.perform(put("/api/boms/" + bomId("V-DA1", "P-BLT")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qtyPer\":24,\"validTo\":\"2028-01-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qtyPer").value(24))
                .andExpect(jsonPath("$.parentItemCode").value("V-DA1"))
                .andExpect(jsonPath("$.childItemCode").value("P-BLT"))
                .andExpect(jsonPath("$.validTo").value("2028-01-01"));
    }

    @Test
    void 수정으로_다른_행과_기간이_겹치면_409다() throws Exception {
        Long tire = bomId("V-DA1", "P-TIR");
        mvc.perform(put("/api/boms/" + tire).contentType(MediaType.APPLICATION_JSON)
                .content("{\"qtyPer\":4,\"validTo\":\"2027-01-01\"}")).andExpect(status().isOk());
        postBom("V-DA1", "P-TIR", 5, null, "2027-01-01").andExpect(status().isCreated());

        // 앞 행의 종료일을 다시 늘리면 뒤 행과 겹친다.
        mvc.perform(put("/api/boms/" + tire).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qtyPer\":4,\"validTo\":\"2027-06-01\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOM_OVERLAP"));
    }

    @Test
    void 없는_BOM을_수정하거나_삭제하면_404다() throws Exception {
        mvc.perform(put("/api/boms/999999").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qtyPer\":1}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/boms/999999")).andExpect(status().isNotFound());
    }

    // ---------- 도우미 ----------

    private ResultActions postBom(String parent, String child, int qty, String option, String validFrom)
            throws Exception {
        String optionJson = option == null ? "null" : "\"" + option + "\"";
        return mvc.perform(post("/api/boms").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"parentItemCode":"%s","childItemCode":"%s","qtyPer":%d,"optionCode":%s,"validFrom":"%s"}
                        """.formatted(parent, child, qty, optionJson, validFrom)));
    }

    private void createItem(String itemCode, String itemType) throws Exception {
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemCode":"%s","shortCode":"T","name":"테스트 품목","itemType":"%s",
                                 "procurementType":"%s","leadTimeHours":1,"safetyStock":0,"lotSize":1}
                                """.formatted(itemCode, itemType, itemType.equals("PART") ? "BUY" : "MAKE")))
                .andExpect(status().isCreated());
    }

    private Long bomId(String parent, String child) {
        return jdbc.queryForObject(
                """
                SELECT b.id FROM bom b JOIN item p ON p.id = b.parent_item_id JOIN item c ON c.id = b.child_item_id
                WHERE p.item_code = ? AND c.item_code = ?
                """, Long.class, parent, child);
    }

    private Map<String, Integer> lowLevelCodes() {
        flush();
        return jdbc.queryForList("SELECT item_code, low_level_code FROM item").stream()
                .collect(Collectors.toMap(row -> (String) row.get("item_code"),
                        row -> ((Number) row.get("low_level_code")).intValue()));
    }
}
