package com.daun.partflow.inventory.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * LOT 선입선출 배정. DB에 의존하지 않는 순수 클래스다(FR-PRD-02).
 *
 * <p>먼저 입고된 LOT부터 필요한 만큼 가져가고, 모자라면 다음 LOT으로 넘어간다.
 * 그래서 한 차에 같은 품목의 LOT이 두 개 이상 들어갈 수 있다.
 */
public final class FifoAllocator {

    /** 배정 대상 LOT과 남은 수량. 목록은 선입선출 순서(입고 시각, id)로 준다. */
    public record LotStock(Long lotId, int remainingQty) {
    }

    /** 어느 LOT에서 몇 개를 쓸지. */
    public record Allocation(Long lotId, int qty) {
    }

    /** shortage가 0보다 크면 그만큼 모자란 것이다(이때도 allocations에는 배정할 수 있었던 만큼이 담긴다). */
    public record Result(List<Allocation> allocations, int shortage) {

        public boolean isSufficient() {
            return shortage == 0;
        }
    }

    private FifoAllocator() {
    }

    public static Result allocate(int requiredQty, List<LotStock> lotsInFifoOrder) {
        if (requiredQty < 0) {
            throw new IllegalArgumentException("필요 수량은 0 이상이어야 합니다: " + requiredQty);
        }
        List<Allocation> allocations = new ArrayList<>();
        int remaining = requiredQty;
        for (LotStock lot : lotsInFifoOrder) {
            if (remaining == 0) {
                break;
            }
            if (lot.remainingQty() <= 0) {
                continue;
            }
            int take = Math.min(remaining, lot.remainingQty());
            allocations.add(new Allocation(lot.lotId(), take));
            remaining -= take;
        }
        return new Result(List.copyOf(allocations), remaining);
    }
}
