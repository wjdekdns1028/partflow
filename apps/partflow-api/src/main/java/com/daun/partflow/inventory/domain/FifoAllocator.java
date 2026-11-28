package com.daun.partflow.inventory.domain;

import java.util.List;

/** LOT 선입선출 배정. DB에 의존하지 않는 순수 클래스다(FR-PRD-02). */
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
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }
}
