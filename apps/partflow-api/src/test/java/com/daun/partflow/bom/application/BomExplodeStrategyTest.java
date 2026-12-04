package com.daun.partflow.bom.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.bom.api.ExplodeNode;
import com.daun.partflow.bom.application.BomProperties.ExplodeStrategy;
import com.daun.partflow.bom.infra.BomMapper;
import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.master.infra.SpecRepository;
import com.daun.partflow.support.IntegrationTest;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * 요구사항 8.2의 비교용 전개 방식: partflow.bom.explode-strategy=memory로 띄워도 정전개 결과가
 * 재귀 조회(기본)와 완전히 같다.
 */
@TestPropertySource(properties = "partflow.bom.explode-strategy=memory")
class BomExplodeStrategyTest extends IntegrationTest {

    @Autowired
    BomQueryService memory;      // 이 컨텍스트의 서비스는 메모리 방식이다
    @Autowired
    BomMapper bomMapper;
    @Autowired
    ItemRepository itemRepository;
    @Autowired
    SpecRepository specRepository;
    @Autowired
    BusinessClock businessClock;

    private BomQueryService recursive() {
        return new BomQueryService(bomMapper, itemRepository, specRepository, businessClock,
                new BomProperties(ExplodeStrategy.RECURSIVE));
    }

    @Test
    void 사양이_있든_없든_두_방식의_트리가_같다() {
        for (String spec : new String[] {"DA1-STD", "DA1-PRM", null}) {
            ExplodeNode byMemory = memory.explode("V-DA1", spec, null);
            ExplodeNode byRecursion = recursive().explode("V-DA1", spec, null);

            assertThat(byMemory).as("사양 %s", spec).isEqualTo(byRecursion);
            assertThat(byMemory.children()).isNotEmpty();
        }
        // 하위 품목에서 시작해도, 유효기간 밖의 날짜여도 같다
        assertThat(memory.explode("A-SEAT", "DA1-PRM", null)).isEqualTo(recursive().explode("A-SEAT", "DA1-PRM", null));
        assertThat(memory.explode("V-DA1", null, LocalDate.parse("2025-06-01")))
                .isEqualTo(recursive().explode("V-DA1", null, LocalDate.parse("2025-06-01")));
        assertThat(memory.explode("P-MTR", null, null).children()).isEmpty();
    }

    @Test
    void 메모리_방식으로도_API가_사양에_맞는_부품만_준다() throws Exception {
        mvc.perform(get("/api/boms/V-DA1/explode").param("spec", "DA1-PRM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCode").value("V-DA1"))
                .andExpect(jsonPath("$..[?(@.itemCode == 'P-LEA')]").isNotEmpty())
                .andExpect(jsonPath("$..[?(@.itemCode == 'P-FAB')]").isEmpty())
                // 볼트: 완성차 20 + 시트 2×8 + 도어 4×6 = 60 (세 경로의 누적 수량)
                .andExpect(jsonPath("$..[?(@.itemCode == 'P-BLT')].totalQty").value(
                        org.hamcrest.Matchers.containsInAnyOrder(20, 16, 24)));
    }

    @Test
    void 기본값은_재귀_조회다() {
        assertThat(new BomProperties(null).explodeStrategy()).isEqualTo(ExplodeStrategy.RECURSIVE);
    }
}
