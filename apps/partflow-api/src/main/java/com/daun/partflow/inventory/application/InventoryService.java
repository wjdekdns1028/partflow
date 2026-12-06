package com.daun.partflow.inventory.application;

import com.daun.partflow.inventory.domain.FifoAllocator;
import com.daun.partflow.inventory.domain.FifoAllocator.Allocation;
import com.daun.partflow.inventory.domain.FifoAllocator.LotStock;
import com.daun.partflow.inventory.domain.Inventory;
import com.daun.partflow.inventory.domain.InventoryLockStrategy;
import com.daun.partflow.inventory.domain.InventoryTx;
import com.daun.partflow.inventory.domain.Lot;
import com.daun.partflow.inventory.infra.InventoryMapper;
import com.daun.partflow.inventory.infra.InventoryMapper.IssueRow;
import com.daun.partflow.inventory.infra.InventoryRepository;
import com.daun.partflow.inventory.infra.InventoryTxRepository;
import com.daun.partflow.inventory.infra.LotRepository;
import com.daun.partflow.master.domain.ItemRegisteredEvent;
import com.daun.partflow.master.domain.ProcurementType;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.data.auditing.DateTimeProvider;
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

    /** 생산 투입으로 LOT 하나에서 꺼낸 결과. */
    public record StockOut(Long lotId, String lotNo, int qty) {
    }

    private final InventoryLockStrategy lockStrategy;
    private final InventoryRepository inventoryRepository;
    private final LotRepository lotRepository;
    private final InventoryTxRepository txRepository;
    private final InventoryMapper inventoryMapper;
    private final DateTimeProvider auditingDateTimeProvider;

    public InventoryService(InventoryLockStrategy lockStrategy, InventoryRepository inventoryRepository,
            LotRepository lotRepository, InventoryTxRepository txRepository, InventoryMapper inventoryMapper,
            DateTimeProvider auditingDateTimeProvider) {
        this.lockStrategy = lockStrategy;
        this.inventoryRepository = inventoryRepository;
        this.lotRepository = lotRepository;
        this.txRepository = txRepository;
        this.inventoryMapper = inventoryMapper;
        this.auditingDateTimeProvider = auditingDateTimeProvider;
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

    /** 여러 품목의 재고 행을 item_id 오름차순으로 잠근다(교착 방지). 조회는 한 번이다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Inventory> lockAll(Collection<Long> itemIds) {
        return lockStrategy.lockAll(itemIds.stream().distinct().sorted().toList());
    }

    /**
     * 생산 투입: 차 한 대에 들어가는 품목들의 AVAILABLE LOT을 선입선출로 잠그고 차감한다. LOT마다 inventory_tx(ISSUE)를 남긴다.
     * 먼저 온 LOT이 모자라면 다음 LOT에서 이어서 꺼내므로, 한 품목의 결과가 여러 LOT일 수 있다.
     *
     * <p>재고 잠금을 쥔 채로 도는 구간이라 DB 왕복을 줄인다(요구사항 8.2): LOT은 품목 묶음으로 한 번에 읽고,
     * 출고 이력은 한 문장으로 남긴다. LOT 잠금 순서는 품목 id, 입고 시각, LOT id다.
     *
     * @param needs {@link #lockAll}로 이미 잠근 재고 행과 필요한 수량. 수량이 충분한지는 호출 전에 확인한다.
     * @return 품목 id 오름차순의 품목별 출고 결과(품목 안에서는 선입선출 순서)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, List<StockOut>> issueAll(Map<Inventory, Integer> needs, Long vehicleId,
            LocalDateTime businessAt) {
        Map<Long, List<Lot>> lotsByItem = lotRepository
                .findAvailableForUpdate(needs.keySet().stream().map(Inventory::getItemId).sorted().toList())
                .stream().collect(Collectors.groupingBy(Lot::getItemId));   // 품목 안의 순서(선입선출)는 유지된다
        Map<Long, List<StockOut>> result = new TreeMap<>();
        List<IssueRow> history = new ArrayList<>();
        needs.entrySet().stream()
                .sorted(Comparator.comparing(need -> need.getKey().getItemId()))
                .forEach(need -> {
                    Inventory inventory = need.getKey();
                    List<StockOut> outs = consume(inventory, need.getValue(),
                            lotsByItem.getOrDefault(inventory.getItemId(), List.of()));
                    outs.forEach(out -> history.add(new IssueRow(inventory.getItemId(), out.lotId(), out.qty())));
                    result.put(inventory.getItemId(), outs);
                });
        if (!history.isEmpty()) {
            inventoryMapper.insertIssues(history, vehicleId, businessAt, auditNow());
        }
        return result;
    }

    /** 한 품목을 선입선출로 차감한다. LOT과 재고 행의 변경은 커밋 때 함께 반영된다. */
    private List<StockOut> consume(Inventory inventory, int qty, List<Lot> lots) {
        FifoAllocator.Result allocation = FifoAllocator.allocate(qty,
                lots.stream().map(lot -> new LotStock(lot.getId(), lot.getRemainingQty())).toList());
        if (!allocation.isSufficient()) {
            // 재고 행의 수량은 충분했는데 LOT 잔량 합이 모자란다: 재고 = LOT 잔량 합 원칙이 깨진 것이다.
            throw new IllegalStateException("재고와 LOT 잔량이 맞지 않습니다: itemId=" + inventory.getItemId()
                    + ", 모자란 수량=" + allocation.shortage());
        }
        Map<Long, Lot> lotById = lots.stream().collect(Collectors.toMap(Lot::getId, Function.identity()));
        List<StockOut> result = new ArrayList<>();
        for (Allocation part : allocation.allocations()) {
            Lot lot = lotById.get(part.lotId());
            lot.consume(part.qty());
            result.add(new StockOut(lot.getId(), lot.getLotNo(), part.qty()));
        }
        inventory.decrease(qty);
        return result;
    }

    /** 감사 컬럼(created_at)에 넣을 실제 시각. 엔티티 저장과 같은 시계를 쓴다. */
    private LocalDateTime auditNow() {
        return auditingDateTimeProvider.getNow().map(LocalDateTime::from).orElseThrow();
    }

    // ---------- 품질: 격리·폐기·복원 (재고 행을 먼저 잠근 뒤 LOT을 잠근다) ----------

    /**
     * 불량 등록: AVAILABLE LOT을 격리하고 남은 수량을 재고에서 뺀다(inventory_tx ADJUST, 음수).
     * AVAILABLE이 아니면(DEPLETED 등) 아무것도 하지 않는다.
     *
     * @return 격리했으면 true
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean quarantine(Inventory inventory, Long lotId, Long qualityIssueId, LocalDateTime businessAt) {
        Lot lot = lotRepository.findByIdForUpdate(lotId).orElseThrow();
        if (lot.getStatus() != com.daun.partflow.inventory.domain.LotStatus.AVAILABLE) {
            return false;
        }
        int qty = lot.getRemainingQty();
        lot.quarantine();
        inventory.decrease(qty);
        txRepository.save(InventoryTx.adjust(inventory.getItemId(), lot.getId(), -qty, qualityIssueId, businessAt));
        return true;
    }

    /**
     * 폐기: 격리 중인 LOT의 잔량을 0으로 하고 DEPLETED로 바꾼다.
     * 재고는 격리 때 이미 뺐으므로 바뀌지 않고 inventory_tx도 남기지 않는다.
     *
     * @return 폐기했으면 true(격리 중이 아니면 false)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean scrap(Long lotId) {
        Lot lot = lotRepository.findByIdForUpdate(lotId).orElseThrow();
        if (lot.getStatus() != com.daun.partflow.inventory.domain.LotStatus.QUARANTINED) {
            return false;
        }
        lot.scrap();
        return true;
    }

    /**
     * 복원: 격리 중인 LOT을 AVAILABLE로 되돌리고 재고를 복원한다(inventory_tx ADJUST, 양수).
     *
     * @return 복원했으면 true(격리 중이 아니면 false)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean release(Inventory inventory, Long lotId, Long qualityIssueId, LocalDateTime businessAt) {
        Lot lot = lotRepository.findByIdForUpdate(lotId).orElseThrow();
        if (lot.getStatus() != com.daun.partflow.inventory.domain.LotStatus.QUARANTINED) {
            return false;
        }
        lot.release();
        inventory.increase(lot.getRemainingQty());
        txRepository.save(InventoryTx.adjust(inventory.getItemId(), lot.getId(), lot.getRemainingQty(),
                qualityIssueId, businessAt));
        return true;
    }
}
