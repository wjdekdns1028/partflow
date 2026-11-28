package com.daun.partflow.mrp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * 요구사항 9.2 골든 테스트의 세 번째: 기준 시각을 2026-12-02T09:00으로 다시 돌리면(발주 없이)
 * P-MTR·P-PNL의 order_by는 기준 시각으로 바뀌고 late = true이다.
 *
 * <p>"발주 없이"를 그대로 재현하려고 자동 발주를 끈다.
 */
@TestPropertySource(properties = "partflow.mrp.auto-release=false")
class MrpGoldenLateTest extends MrpIntegrationTest {

    @Test
    void 기준_시각이_12월_2일_9시면_모터와_패널이_late다() throws Exception {
        // 시계를 2026-12-02T09:00으로 보낸다(실제 시계 API). 그 뒤에 계획을 등록하고 수동 실행한다.
        tick("2026-12-02T09:00:00").andExpect(status().isOk());
        createGoldenPlans();

        JsonNode run = runMrp();

        assertThat(run.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(run.get("baseAt").asText()).isEqualTo("2026-12-02T09:00:00");
        assertThat(run.get("plannedOrderCount").asInt()).isEqualTo(6);
        assertThat(count("purchase_order")).isZero();   // 발주 없이

        Map<String, JsonNode> rows = results(run.get("runNo").asText());
        assertThat(rows).hasSize(7);

        // 원래 order_by가 기준 시각보다 이른 두 품목: 모터 06:00, 패널 08:00
        assertThat(rows.get("P-MTR").get("orderBy").asText()).isEqualTo("2026-12-02T09:00:00");
        assertThat(rows.get("P-MTR").get("late").asBoolean()).isTrue();
        assertThat(rows.get("P-PNL").get("orderBy").asText()).isEqualTo("2026-12-02T09:00:00");
        assertThat(rows.get("P-PNL").get("late").asBoolean()).isTrue();

        // 나머지는 order_by가 그대로이고 late가 아니다.
        assertThat(rows.get("P-FRM").get("orderBy").asText()).isEqualTo("2026-12-02T10:00:00");
        assertThat(rows.get("P-TIR").get("orderBy").asText()).isEqualTo("2026-12-02T12:00:00");
        assertThat(rows.get("P-LEA").get("orderBy").asText()).isEqualTo("2026-12-02T12:00:00");
        assertThat(rows.get("P-BLT").get("orderBy").asText()).isEqualTo("2026-12-02T16:00:00");
        assertThat(rows.get("P-FAB").get("orderBy").isNull()).isTrue();
        for (String code : new String[] {"P-FRM", "P-TIR", "P-LEA", "P-BLT", "P-FAB"}) {
            assertThat(rows.get(code).get("late").asBoolean()).as(code).isFalse();
        }

        // 수량은 첫 실행 표와 같다(기준 시각만 다르고 발주가 없으므로).
        assertThat(rows.get("P-MTR").get("plannedQty").asInt()).isEqualTo(58);
        assertThat(rows.get("P-PNL").get("plannedQty").asInt()).isEqualTo(56);
        assertThat(rows.get("P-MTR").get("needBy").asText()).isEqualTo("2026-12-02T22:00:00");
    }

    @Test
    void 자동_발주를_끄면_발주를_만들지_않고_계산_결과만_남긴다() throws Exception {
        createGoldenPlans();

        JsonNode run = runMrp();

        assertThat(run.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(run.get("plannedOrderCount").asInt()).isEqualTo(6);
        assertThat(count("purchase_order")).isZero();
        assertThat(count("mrp_result")).isEqualTo(7);
    }
}
