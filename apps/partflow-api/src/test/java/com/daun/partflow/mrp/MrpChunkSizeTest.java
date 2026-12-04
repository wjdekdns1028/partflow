package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** 요구사항 8.2: chunk 크기(partflow.mrp.chunk-size)를 바꿔도 MRP 결과는 같다. 7개 품목을 2개씩 끊어 처리한다. */
@TestPropertySource(properties = "partflow.mrp.chunk-size=2")
class MrpChunkSizeTest extends MrpIntegrationTest {

    @Test
    void chunk_크기가_2여도_골든_결과와_같다() throws Exception {
        createGoldenPlans();

        JsonNode run = runMrp();

        assertThat(run.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(run.get("plannedOrderCount").asInt()).isEqualTo(6);
        Map<String, JsonNode> rows = results("MRP-261201-001");
        assertThat(rows.keySet()).containsExactly("P-TIR", "P-BLT", "P-FAB", "P-FRM", "P-LEA", "P-MTR", "P-PNL");
        assertThat(rows.get("P-BLT").get("plannedQty").asInt()).isEqualTo(800);
        assertThat(rows.get("P-MTR").get("plannedQty").asInt()).isEqualTo(58);
        assertThat(rows.get("P-FAB").get("plannedQty").asInt()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE status = 'SENT'", Integer.class))
                .isEqualTo(6);
    }
}
