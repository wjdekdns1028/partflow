package com.daun.partflow.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daun.partflow.inventory.domain.FifoAllocator;
import com.daun.partflow.inventory.domain.FifoAllocator.Allocation;
import com.daun.partflow.inventory.domain.FifoAllocator.LotStock;
import com.daun.partflow.inventory.domain.FifoAllocator.Result;
import java.util.List;
import org.junit.jupiter.api.Test;

/** FR-PRD-02: 먼저 입고된 LOT부터 쓴다. 목록은 이미 선입선출 순서(입고 시각, id)로 정렬돼 들어온다. */
class FifoAllocatorTest {

    @Test
    void 첫_LOT으로_충분하면_그_LOT에서만_쓴다() {
        Result result = FifoAllocator.allocate(60, List.of(lot(1, 150), lot(2, 100)));

        assertThat(result.allocations()).containsExactly(new Allocation(1L, 60));
        assertThat(result.isSufficient()).isTrue();
    }

    @Test
    void 첫_LOT이_모자라면_다_쓰고_다음_LOT에서_나머지를_쓴다() {
        // 볼트 60개가 필요한데 먼저 온 LOT에 30개뿐이다.
        Result result = FifoAllocator.allocate(60, List.of(lot(1, 30), lot(2, 100)));

        assertThat(result.allocations()).containsExactly(new Allocation(1L, 30), new Allocation(2L, 30));
        assertThat(result.shortage()).isZero();
    }

    @Test
    void 세_LOT에_걸쳐_쓸_수도_있다() {
        Result result = FifoAllocator.allocate(10, List.of(lot(1, 3), lot(2, 4), lot(3, 20)));

        assertThat(result.allocations())
                .containsExactly(new Allocation(1L, 3), new Allocation(2L, 4), new Allocation(3L, 3));
        assertThat(result.isSufficient()).isTrue();
    }

    @Test
    void 필요한_만큼_딱_맞으면_LOT을_모두_쓴다() {
        Result result = FifoAllocator.allocate(7, List.of(lot(1, 3), lot(2, 4)));

        assertThat(result.allocations()).containsExactly(new Allocation(1L, 3), new Allocation(2L, 4));
        assertThat(result.isSufficient()).isTrue();
    }

    @Test
    void 받은_순서를_바꾸지_않는다() {
        // 뒤에 온 LOT의 잔량이 더 많아도 앞의 LOT부터 쓴다.
        Result result = FifoAllocator.allocate(5, List.of(lot(9, 2), lot(1, 100)));

        assertThat(result.allocations()).containsExactly(new Allocation(9L, 2), new Allocation(1L, 3));
    }

    @Test
    void 잔량이_0인_LOT은_건너뛴다() {
        Result result = FifoAllocator.allocate(5, List.of(lot(1, 0), lot(2, 5)));

        assertThat(result.allocations()).containsExactly(new Allocation(2L, 5));
    }

    @Test
    void 전부_합쳐도_모자라면_모자란_수량을_알려준다() {
        Result result = FifoAllocator.allocate(60, List.of(lot(1, 30), lot(2, 10)));

        assertThat(result.isSufficient()).isFalse();
        assertThat(result.shortage()).isEqualTo(20);
        assertThat(result.allocations()).containsExactly(new Allocation(1L, 30), new Allocation(2L, 10));
    }

    @Test
    void LOT이_하나도_없으면_전부_모자란다() {
        Result result = FifoAllocator.allocate(4, List.of());

        assertThat(result.allocations()).isEmpty();
        assertThat(result.shortage()).isEqualTo(4);
    }

    @Test
    void 필요_수량이_0이면_아무것도_배정하지_않는다() {
        Result result = FifoAllocator.allocate(0, List.of(lot(1, 10)));

        assertThat(result.allocations()).isEmpty();
        assertThat(result.isSufficient()).isTrue();
    }

    @Test
    void 필요_수량이_음수면_예외다() {
        assertThatThrownBy(() -> FifoAllocator.allocate(-1, List.of(lot(1, 10))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static LotStock lot(long id, int remaining) {
        return new LotStock(id, remaining);
    }
}
