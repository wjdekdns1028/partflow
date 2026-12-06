package com.daun.partflow.inventory.domain;

import java.util.List;

/**
 * 재고를 바꾸기 전에 재고 행을 확보하는 방법(요구사항 3.2).
 *
 * <p>기본 구현은 행 잠금(SELECT … FOR UPDATE)이다. 낙관적 락 구현(버전 검사)은 8.2의 비교 측정에만 쓴다
 * (partflow.inventory.lock-strategy).
 */
public interface InventoryLockStrategy {

    /** 품목의 재고 행을 잠그고 돌려준다. 행은 품목 등록 때 만들어져 있어야 한다. */
    Inventory lock(Long itemId);

    /**
     * 여러 품목의 재고 행을 item_id 오름차순으로 확보한다(교착 방지). 차 생산처럼 품목이 여럿일 때 한 번의 조회로 끝낸다.
     *
     * @param sortedItemIds 중복 없이 오름차순으로 정렬된 품목 id
     */
    List<Inventory> lockAll(List<Long> sortedItemIds);
}
