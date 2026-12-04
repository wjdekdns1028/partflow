package com.daun.partflow.inventory.infra;

import com.daun.partflow.inventory.domain.Inventory;
import com.daun.partflow.inventory.domain.InventoryLockStrategy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 기본 전략: 재고 행을 SELECT … FOR UPDATE로 잠근다. 같은 품목의 입고·생산은 줄을 서서 처리된다. */
@Component
@ConditionalOnProperty(name = "partflow.inventory.lock-strategy", havingValue = "pessimistic", matchIfMissing = true)
public class PessimisticInventoryLock implements InventoryLockStrategy {

    private final InventoryRepository inventoryRepository;

    public PessimisticInventoryLock(InventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    @Override
    public Inventory lock(Long itemId) {
        return inventoryRepository.findByItemIdForUpdate(itemId)
                .orElseThrow(() -> new IllegalStateException(
                        "재고 행이 없습니다(BUY 품목은 등록 때 만들어져야 합니다): itemId=" + itemId));
    }
}
