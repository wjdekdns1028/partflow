package com.daun.partflow.bom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daun.partflow.bom.domain.BomEdge;
import com.daun.partflow.bom.domain.LlcCalculator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** FR-BOM-07: LLC는 품목이 BOM에 나타나는 가장 깊은 레벨이다. */
class LlcCalculatorTest {

    // 시드 BOM과 같은 모양
    static final long V_DA1 = 1, A_SEAT = 2, A_DOOR = 3, P_FRM = 4, P_FAB = 5, P_LEA = 6, P_PNL = 7, P_MTR = 8,
            P_TIR = 9, P_BLT = 10;
    static final List<Long> SEED_ITEMS = List.of(V_DA1, A_SEAT, A_DOOR, P_FRM, P_FAB, P_LEA, P_PNL, P_MTR, P_TIR, P_BLT);
    static final List<BomEdge> SEED_EDGES = List.of(
            edge(V_DA1, A_SEAT), edge(V_DA1, A_DOOR), edge(V_DA1, P_TIR), edge(V_DA1, P_BLT),
            edge(A_SEAT, P_FRM), edge(A_SEAT, P_FAB), edge(A_SEAT, P_LEA), edge(A_SEAT, P_BLT),
            edge(A_DOOR, P_PNL), edge(A_DOOR, P_MTR), edge(A_DOOR, P_BLT));

    @Test
    void 시드_BOM의_LLC는_요구사항과_같다() {
        Map<Long, Integer> llc = LlcCalculator.calculate(SEED_ITEMS, SEED_EDGES);

        assertThat(llc).containsEntry(V_DA1, 0)
                .containsEntry(A_SEAT, 1).containsEntry(A_DOOR, 1).containsEntry(P_TIR, 1)
                .containsEntry(P_FRM, 2).containsEntry(P_FAB, 2).containsEntry(P_LEA, 2)
                .containsEntry(P_PNL, 2).containsEntry(P_MTR, 2);
    }

    @Test
    void 여러_레벨에_나오는_품목은_가장_깊은_레벨이다() {
        // P-BLT는 V-DA1 바로 아래(레벨 1)와 A-SEAT·A-DOOR 아래(레벨 2)에 모두 나온다.
        Map<Long, Integer> llc = LlcCalculator.calculate(SEED_ITEMS, SEED_EDGES);

        assertThat(llc).containsEntry(P_BLT, 2);
    }

    @Test
    void BOM에_없는_품목은_0이다() {
        Map<Long, Integer> llc = LlcCalculator.calculate(List.of(1L, 2L, 99L), List.of(edge(1, 2)));

        assertThat(llc).containsEntry(99L, 0).hasSize(3);
    }

    @Test
    void 한_줄로_이어진_BOM은_레벨이_하나씩_깊어진다() {
        Map<Long, Integer> llc = LlcCalculator.calculate(List.of(1L, 2L, 3L, 4L),
                List.of(edge(1, 2), edge(2, 3), edge(3, 4)));

        assertThat(llc).containsExactlyInAnyOrderEntriesOf(Map.of(1L, 0, 2L, 1, 3L, 2, 4L, 3));
    }

    @Test
    void 최상위_품목이_여러_개여도_각각_0에서_시작한다() {
        // 1 → 3, 2 → 4 → 3  : 3은 2 쪽 경로가 더 깊다.
        Map<Long, Integer> llc = LlcCalculator.calculate(List.of(1L, 2L, 3L, 4L),
                List.of(edge(1, 3), edge(2, 4), edge(4, 3)));

        assertThat(llc).containsExactlyInAnyOrderEntriesOf(Map.of(1L, 0, 2L, 0, 4L, 1, 3L, 2));
    }

    @Test
    void 같은_부모_자식이_여러_줄이어도_결과는_같다() {
        // 옵션이나 유효기간이 달라 같은 부모·자식 행이 여러 개일 수 있다.
        Map<Long, Integer> llc = LlcCalculator.calculate(List.of(1L, 2L), List.of(edge(1, 2), edge(1, 2)));

        assertThat(llc).containsExactlyInAnyOrderEntriesOf(Map.of(1L, 0, 2L, 1));
    }

    @Test
    void 순환이_있는_입력은_계산하지_않고_예외를_낸다() {
        assertThatThrownBy(() -> LlcCalculator.calculate(List.of(1L, 2L, 3L),
                List.of(edge(1, 2), edge(2, 3), edge(3, 1))))
                .isInstanceOf(IllegalStateException.class);
    }

    private static BomEdge edge(long parent, long child) {
        return new BomEdge(parent, child);
    }
}
