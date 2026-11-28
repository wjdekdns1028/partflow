package com.daun.partflow.bom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** FR-BOM-04·05·06: 정전개, 역전개, 적용 규칙(유효기간·옵션). */
class BomExplodeApiTest extends IntegrationTest {

    @Autowired
    ObjectMapper objectMapper;

    // ---------- 정전개: 사양 옵션 (M1 완료 기준) ----------

    @Test
    void DA1_PRM_정전개에는_가죽_시트커버가_있고_직물_시트커버는_없다() throws Exception {
        List<JsonNode> nodes = explode("/api/boms/V-DA1/explode?spec=DA1-PRM");

        assertThat(codes(nodes)).contains("P-LEA").doesNotContain("P-FAB");
        assertThat(codes(nodes)).containsExactlyInAnyOrder(
                "V-DA1", "A-SEAT", "A-DOOR", "P-TIR", "P-BLT", "P-BLT", "P-BLT", "P-FRM", "P-LEA", "P-PNL", "P-MTR");

        JsonNode leather = only(nodes, "P-LEA");
        assertThat(leather.get("level").asInt()).isEqualTo(2);
        assertThat(leather.get("qtyPer").asInt()).isEqualTo(1);
        assertThat(leather.get("totalQty").asLong()).isEqualTo(2);   // 차 1대에 시트 2개 × 커버 1개
        assertThat(leather.get("optionCode").asText()).isEqualTo("LEATHER");
    }

    @Test
    void DA1_STD_정전개에는_직물_시트커버가_있고_가죽_시트커버는_없다() throws Exception {
        List<JsonNode> nodes = explode("/api/boms/V-DA1/explode?spec=DA1-STD");

        assertThat(codes(nodes)).contains("P-FAB").doesNotContain("P-LEA");
        assertThat(only(nodes, "P-FAB").get("optionCode").asText()).isEqualTo("FABRIC");
    }

    @Test
    void 사양을_안_주면_모든_옵션을_포함하고_옵션_코드를_표시한다() throws Exception {
        List<JsonNode> nodes = explode("/api/boms/V-DA1/explode");

        assertThat(codes(nodes)).contains("P-FAB", "P-LEA");
        assertThat(only(nodes, "P-FAB").get("optionCode").asText()).isEqualTo("FABRIC");
        assertThat(only(nodes, "P-LEA").get("optionCode").asText()).isEqualTo("LEATHER");
        assertThat(only(nodes, "P-FRM").get("optionCode").isNull()).isTrue();
    }

    // ---------- 정전개: 트리와 누적 수량 ----------

    @Test
    void 노드마다_level과_qtyPer와_루트_1개_기준_totalQty를_담는다() throws Exception {
        List<JsonNode> nodes = explode("/api/boms/V-DA1/explode?spec=DA1-STD");

        JsonNode root = nodes.get(0);
        assertThat(root.get("itemCode").asText()).isEqualTo("V-DA1");
        assertThat(root.get("level").asInt()).isZero();
        assertThat(root.get("totalQty").asLong()).isEqualTo(1);

        assertThat(only(nodes, "A-SEAT").get("totalQty").asLong()).isEqualTo(2);
        assertThat(only(nodes, "A-DOOR").get("totalQty").asLong()).isEqualTo(4);
        assertThat(only(nodes, "P-TIR").get("totalQty").asLong()).isEqualTo(4);
        assertThat(only(nodes, "P-FRM").get("totalQty").asLong()).isEqualTo(2);
        assertThat(only(nodes, "P-FAB").get("totalQty").asLong()).isEqualTo(2);
        assertThat(only(nodes, "P-PNL").get("totalQty").asLong()).isEqualTo(4);
        assertThat(only(nodes, "P-MTR").get("totalQty").asLong()).isEqualTo(4);
    }

    @Test
    void 여러_경로에_나오는_볼트는_경로마다_노드가_있고_합이_차_1대분_60개다() throws Exception {
        List<JsonNode> nodes = explode("/api/boms/V-DA1/explode?spec=DA1-STD");

        List<JsonNode> bolts = nodes.stream().filter(n -> n.get("itemCode").asText().equals("P-BLT")).toList();
        assertThat(bolts).extracting(n -> n.get("level").asInt(), n -> n.get("qtyPer").asInt(),
                        n -> n.get("totalQty").asLong())
                .containsExactlyInAnyOrder(
                        tuple(1, 20, 20L),    // 차체에 직접 20개
                        tuple(2, 8, 16L),     // 시트 2개 × 8개
                        tuple(2, 6, 24L));    // 도어 4개 × 6개
        assertThat(bolts.stream().mapToLong(n -> n.get("totalQty").asLong()).sum()).isEqualTo(60);
    }

    @Test
    void 응답은_트리_구조다() throws Exception {
        mvc.perform(get("/api/boms/V-DA1/explode").param("spec", "DA1-PRM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCode").value("V-DA1"))
                .andExpect(jsonPath("$.children.length()").value(4))
                .andExpect(jsonPath("$.children[0].itemCode").value("A-DOOR"))
                .andExpect(jsonPath("$.children[0].children.length()").value(3))
                .andExpect(jsonPath("$.children[1].itemCode").value("A-SEAT"))
                .andExpect(jsonPath("$.children[1].children[?(@.itemCode == 'P-LEA')].totalQty").value(2))
                .andExpect(jsonPath("$.children[3].itemCode").value("P-TIR"))
                .andExpect(jsonPath("$.children[3].children.length()").value(0));
    }

    @Test
    void 중간_품목부터_정전개할_수_있다() throws Exception {
        List<JsonNode> nodes = explode("/api/boms/A-SEAT/explode?spec=DA1-PRM");

        assertThat(codes(nodes)).containsExactlyInAnyOrder("A-SEAT", "P-FRM", "P-LEA", "P-BLT");
        assertThat(only(nodes, "P-BLT").get("totalQty").asLong()).isEqualTo(8);
    }

    // ---------- 적용 규칙: 유효기간 ----------

    @Test
    void 기준일에_유효하지_않은_BOM은_빠진다() throws Exception {
        // 시드 BOM은 2026-01-01부터 유효하다.
        assertThat(codes(explode("/api/boms/V-DA1/explode?date=2025-12-31"))).containsExactly("V-DA1");
        assertThat(codes(explode("/api/boms/V-DA1/explode?date=2026-01-01"))).contains("A-SEAT", "P-BLT");
    }

    @Test
    void 기준일을_안_주면_업무_시각의_오늘이고_미래에_시작하는_BOM은_빠진다() throws Exception {
        // 업무 시각은 2026-12-01. 2027-01-01부터 유효한 와이퍼를 도어에 추가한다.
        mvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content("""
                {"itemCode":"P-WPR","shortCode":"WPR","name":"와이퍼","itemType":"PART","procurementType":"BUY",
                 "leadTimeHours":8,"safetyStock":0,"lotSize":1}
                """)).andExpect(status().isCreated());
        mvc.perform(post("/api/boms").contentType(MediaType.APPLICATION_JSON).content("""
                {"parentItemCode":"A-DOOR","childItemCode":"P-WPR","qtyPer":1,"validFrom":"2027-01-01"}
                """)).andExpect(status().isCreated());

        assertThat(codes(explode("/api/boms/V-DA1/explode"))).doesNotContain("P-WPR");
        assertThat(codes(explode("/api/boms/V-DA1/explode?date=2026-12-31"))).doesNotContain("P-WPR");

        List<JsonNode> later = explode("/api/boms/V-DA1/explode?date=2027-01-01");
        assertThat(only(later, "P-WPR").get("totalQty").asLong()).isEqualTo(4);   // 도어 4개 × 1개
    }

    // ---------- 정전개: 실패 ----------

    @Test
    void 없는_품목이나_사양이면_404다() throws Exception {
        mvc.perform(get("/api/boms/V-NONE/explode"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/boms/V-DA1/explode").param("spec", "DA1-NONE"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void 날짜_형식이_틀리면_400이다() throws Exception {
        mvc.perform(get("/api/boms/V-DA1/explode").param("date", "2026/12/01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields.date").exists());
    }

    // ---------- 역전개 ----------

    @Test
    void 볼트_역전개는_경로마다_한_행씩_다섯_행이다() throws Exception {
        JsonNode rows = getJson("/api/boms/P-BLT/where-used");

        assertThat(rows).extracting(r -> r.get("itemCode").asText(), r -> r.get("level").asInt(),
                        r -> r.get("qtyPer").asInt(), r -> r.get("totalQty").asLong(), r -> r.get("path").asText())
                .containsExactlyInAnyOrder(
                        tuple("A-DOOR", 1, 6, 6L, "P-BLT < A-DOOR"),
                        tuple("A-SEAT", 1, 8, 8L, "P-BLT < A-SEAT"),
                        tuple("V-DA1", 1, 20, 20L, "P-BLT < V-DA1"),
                        tuple("V-DA1", 2, 4, 24L, "P-BLT < A-DOOR < V-DA1"),
                        tuple("V-DA1", 2, 2, 16L, "P-BLT < A-SEAT < V-DA1"));
    }

    @Test
    void 가죽_시트커버_역전개는_최상위_완성차까지_올라간다() throws Exception {
        JsonNode rows = getJson("/api/boms/P-LEA/where-used");

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("itemCode").asText()).isEqualTo("A-SEAT");
        assertThat(rows.get(0).get("level").asInt()).isEqualTo(1);
        assertThat(rows.get(0).get("optionCode").asText()).isEqualTo("LEATHER");
        assertThat(rows.get(1).get("itemCode").asText()).isEqualTo("V-DA1");
        assertThat(rows.get(1).get("level").asInt()).isEqualTo(2);
        assertThat(rows.get(1).get("totalQty").asLong()).isEqualTo(2);
        assertThat(rows.get(1).get("path").asText()).isEqualTo("P-LEA < A-SEAT < V-DA1");
    }

    @Test
    void 최상위_품목의_역전개는_빈_목록이다() throws Exception {
        assertThat(getJson("/api/boms/V-DA1/where-used")).isEmpty();
    }

    @Test
    void 없는_품목의_역전개는_404다() throws Exception {
        mvc.perform(get("/api/boms/P-NONE/where-used"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- 도우미 ----------

    /** 정전개 응답 트리를 루트부터 차례로 펼친 목록. */
    private List<JsonNode> explode(String url) throws Exception {
        List<JsonNode> flat = new ArrayList<>();
        collect(getJson(url), flat);
        return flat;
    }

    private void collect(JsonNode node, List<JsonNode> flat) {
        flat.add(node);
        node.get("children").forEach(child -> collect(child, flat));
    }

    private JsonNode getJson(String url) throws Exception {
        String body = mvc.perform(get(url)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    private List<String> codes(List<JsonNode> nodes) {
        return nodes.stream().map(n -> n.get("itemCode").asText()).toList();
    }

    private JsonNode only(List<JsonNode> nodes, String itemCode) {
        List<JsonNode> found = nodes.stream().filter(n -> n.get("itemCode").asText().equals(itemCode)).toList();
        assertThat(found).as(itemCode + " 노드는 하나여야 한다").hasSize(1);
        return found.get(0);
    }
}
