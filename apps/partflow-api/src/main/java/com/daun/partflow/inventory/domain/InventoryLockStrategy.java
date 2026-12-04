package com.daun.partflow.inventory.domain;

/**
 * 재고를 바꾸기 전에 재고 행을 확보하는 방법(요구사항 3.2).
 *
 * <p>기본 구현은 행 잠금(SELECT … FOR UPDATE)이다. 낙관적 락 구현(버전 검사)은 8.2의 비교 측정에만 쓴다
 * (partflow.inventory.lock-strategy).
 */
public interface InventoryLockStrategy {

    /** 품목의 재고 행을 잠그고 돌려준다. 행은 품목 등록 때 만들어져 있어야 한다. */
    Inventory lock(Long itemId);
}
