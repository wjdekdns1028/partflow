package com.daun.partflow.bom;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daun.partflow.bom.domain.BomCycleChecker;
import com.daun.partflow.bom.domain.BomEdge;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** FR-BOM-03: 새 자식에서 정전개했을 때 부모가 나오면 순환이다. 최대 깊이는 10. */
class BomCycleCheckerTest {

    @Test
    void 부모와_자식이_같으면_순환이다() {
        assertError(() -> BomCycleChecker.check(List.of(), 1L, 1L), ErrorCode.BOM_CYCLE);
    }

    @Test
    void 이미_있는_연결을_거꾸로_등록하면_순환이다() {
        // 1 → 2 가 있는데 2 → 1 을 등록
        assertError(() -> BomCycleChecker.check(List.of(edge(1, 2)), 2L, 1L), ErrorCode.BOM_CYCLE);
    }

    @Test
    void 여러_단계를_거쳐_돌아와도_순환이다() {
        // 1 → 2 → 3 이 있는데 3 → 1 을 등록
        assertError(() -> BomCycleChecker.check(List.of(edge(1, 2), edge(2, 3)), 3L, 1L), ErrorCode.BOM_CYCLE);
    }

    @Test
    void 가지가_갈라진_아래쪽에서_돌아와도_순환이다() {
        // 1 → 2, 1 → 3, 3 → 4 가 있는데 4 → 1 을 등록
        assertError(() -> BomCycleChecker.check(List.of(edge(1, 2), edge(1, 3), edge(3, 4)), 4L, 1L),
                ErrorCode.BOM_CYCLE);
    }

    @Test
    void 순환이_없으면_통과한다() {
        List<BomEdge> edges = List.of(edge(1, 2), edge(1, 3), edge(2, 4));

        assertThatCode(() -> BomCycleChecker.check(edges, 3L, 5L)).doesNotThrowAnyException();
    }

    @Test
    void 같은_자식을_여러_부모가_써도_순환이_아니다() {
        // 1 → 2, 1 → 3, 2 → 4 가 있고 3 → 4 를 등록(다이아몬드)
        List<BomEdge> edges = List.of(edge(1, 2), edge(1, 3), edge(2, 4));

        assertThatCode(() -> BomCycleChecker.check(edges, 3L, 4L)).doesNotThrowAnyException();
    }

    @Test
    void 가장_깊은_레벨이_10이면_통과한다() {
        // 0 → 1 → … → 9 (레벨 9까지) 에 9 → 10 을 등록하면 레벨 10
        assertThatCode(() -> BomCycleChecker.check(chain(0, 9), 9L, 10L)).doesNotThrowAnyException();
    }

    @Test
    void 가장_깊은_레벨이_10을_넘으면_너무_깊다() {
        // 0 → 1 → … → 10 (레벨 10까지) 에 10 → 11 을 등록하면 레벨 11
        assertError(() -> BomCycleChecker.check(chain(0, 10), 10L, 11L), ErrorCode.BOM_TOO_DEEP);
    }

    @Test
    void 위쪽_깊이와_아래쪽_깊이를_합쳐서_판단한다() {
        // 위: 0 → … → 6 (부모 6의 레벨 6), 아래: 100 → … → 104 (자식 100 아래로 4단계)
        // 6 → 100 을 등록하면 가장 깊은 레벨은 6 + 1 + 4 = 11
        List<BomEdge> edges = new ArrayList<>(chain(0, 6));
        edges.addAll(chain(100, 104));

        assertError(() -> BomCycleChecker.check(edges, 6L, 100L), ErrorCode.BOM_TOO_DEEP);
        // 한 단계 위(레벨 5)에 붙이면 5 + 1 + 4 = 10 이라 통과
        assertThatCode(() -> BomCycleChecker.check(edges, 5L, 100L)).doesNotThrowAnyException();
    }

    /** from → from+1 → … → to */
    private static List<BomEdge> chain(long from, long to) {
        List<BomEdge> edges = new ArrayList<>();
        for (long id = from; id < to; id++) {
            edges.add(edge(id, id + 1));
        }
        return edges;
    }

    private static BomEdge edge(long parent, long child) {
        return new BomEdge(parent, child);
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(expected);
    }
}
