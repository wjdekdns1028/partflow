package com.daun.partflow.inventory.application;

import com.daun.partflow.inventory.domain.Inventory;
import com.daun.partflow.inventory.domain.InventoryLockStrategy;
import com.daun.partflow.inventory.domain.InventoryTx;
import com.daun.partflow.inventory.domain.Lot;
import com.daun.partflow.inventory.infra.InventoryRepository;
import com.daun.partflow.inventory.infra.InventoryTxRepository;
import com.daun.partflow.inventory.infra.LotRepository;
import com.daun.partflow.master.domain.ItemRegisteredEvent;
import com.daun.partflow.master.domain.ProcurementType;
import java.time.LocalDateTime;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 재고를 바꾸는 유일한 창구. 다른 패키지(입고, 생산, 품질)는 여기를 거쳐서만 재고를 바꾼다.
 * 호출한 쪽의 트랜잭션 안에서 돈다. 재고를 직접 수정하는 API는 없다.
 */
@Service
public class InventoryService {

    /** 입고로 재고에 들어간 결과. */
    public record StockIn(Long lotId, String lotNo, int onHandAfter) {
    }

    private final InventoryLockStrategy lockStrategy;
    private final InventoryRepository inventoryRepository;
    private final LotRepository lotRepository;
    private final InventoryTxRepository txRepository;

    public InventoryService(InventoryLockStrategy lockStrategy, InventoryRepository inventoryRepository,
            LotRepository lotRepository, InventoryTxRepository txRepository) {
        this.lockStrategy = lockStrategy;
        this.inventoryRepository = inventoryRepository;
        this.lotRepository = lotRepository;
        this.txRepository = txRepository;
    }

    /** BUY 품목이 등록되면 같은 트랜잭션에서 재고 0인 행을 만든다(FR-BOM-01). MAKE 품목은 만들지 않는다. */
    @EventListener
    public void onItemRegistered(ItemRegisteredEvent event) {
        if (event.procurementType() == ProcurementType.BUY) {
            inventoryRepository.save(Inventory.empty(event.itemId()));
        }
    }

    /** 재고 행을 잠근다. 재고를 바꾸는 처리는 번호 발급이나 LOT 작업보다 먼저 이것을 부른다(잠금 순서). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Inventory lock(Long itemId) {
        return lockStrategy.lock(itemId);
    }

    /**
     * 입고: LOT을 만들고, 재고를 늘리고, inventory_tx(GR)를 남긴다.
     *
     * @param inventory {@link #lock}으로 이미 잠근 재고 행
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockIn receive(Inventory inventory, String lotNo, Long supplierId, Long goodsReceiptId, int qty,
            LocalDateTime businessAt) {
        Lot lot = lotRepository.save(Lot.received(lotNo, inventory.getItemId(), supplierId, goodsReceiptId, qty,
                businessAt));
        inventory.increase(qty);
        txRepository.save(InventoryTx.goodsReceipt(inventory.getItemId(), lot.getId(), qty, goodsReceiptId,
                businessAt));
        return new StockIn(lot.getId(), lot.getLotNo(), inventory.getOnHandQty());
    }
}
