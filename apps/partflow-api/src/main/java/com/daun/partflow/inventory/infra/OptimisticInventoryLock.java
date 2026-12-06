package com.daun.partflow.inventory.infra;

import com.daun.partflow.inventory.domain.Inventory;
import com.daun.partflow.inventory.domain.InventoryLockStrategy;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 비교 측정용 전략(요구사항 8.2): 재고 행을 잠그지 않고 읽는다. 저장할 때 버전(inventory.version)이 읽었을 때와
 * 다르면 다른 요청이 먼저 바꾼 것이라 실패하고(OptimisticLockingFailureException), 요청은 롤백돼 503이 된다.
 * 기본 전략은 {@link PessimisticInventoryLock}이다.
 */
@Component
@ConditionalOnProperty(name = "partflow.inventory.lock-strategy", havingValue = "optimistic")
public class OptimisticInventoryLock implements InventoryLockStrategy {

    private final InventoryRepository inventoryRepository;

    public OptimisticInventoryLock(InventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    @Override
    public Inventory lock(Long itemId) {
        return inventoryRepository.findByItemId(itemId)
                .orElseThrow(() -> new IllegalStateException(
                        "재고 행이 없습니다(BUY 품목은 등록 때 만들어져야 합니다): itemId=" + itemId));
    }

    @Override
    public List<Inventory> lockAll(List<Long> sortedItemIds) {
        List<Inventory> rows = inventoryRepository.findAllByItemIds(sortedItemIds);
        if (rows.size() != sortedItemIds.size()) {
            throw new IllegalStateException(
                    "재고 행이 없습니다(BUY 품목은 등록 때 만들어져야 합니다): itemIds=" + sortedItemIds);
        }
        return rows;
    }
}
