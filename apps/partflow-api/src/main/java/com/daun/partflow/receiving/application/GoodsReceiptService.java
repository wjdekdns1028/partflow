package com.daun.partflow.receiving.application;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.common.sequence.NumberSequence;
import com.daun.partflow.inventory.application.InventoryService;
import com.daun.partflow.inventory.application.InventoryService.StockIn;
import com.daun.partflow.inventory.domain.Inventory;
import com.daun.partflow.inventory.domain.Lot;
import com.daun.partflow.inventory.infra.LotRepository;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.purchase.domain.Delivery;
import com.daun.partflow.purchase.domain.PoStatus;
import com.daun.partflow.purchase.domain.PurchaseOrder;
import com.daun.partflow.purchase.infra.DeliveryRepository;
import com.daun.partflow.purchase.infra.PurchaseOrderRepository;
import com.daun.partflow.receiving.api.GoodsReceiptRequest;
import com.daun.partflow.receiving.api.GoodsReceiptResponse;
import com.daun.partflow.receiving.domain.GoodsReceipt;
import com.daun.partflow.receiving.domain.GoodsReceivedEvent;
import com.daun.partflow.receiving.infra.GoodsReceiptRepository;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 입고(FR-GR-01~03). 아래를 한 트랜잭션으로 처리한다.
 * 입고 기록 → LOT 생성 → 재고 증가 → inventory_tx → 납품 ARRIVED → 발주 PARTIAL·RECEIVED.
 *
 * <p>잠금 순서는 항상 delivery → purchase_order → inventory다(요구사항 3.2). 번호 발급과 LOT 생성은
 * 재고 행을 잠근 뒤에 한다. 같은 품목의 입고가 동시에 와도 재고 행에서 줄을 서므로 교착이 없다.
 */
@Service
public class GoodsReceiptService {

    /** created가 false면 멱등 재요청이라 기존 입고를 그대로 돌려준 것이다. */
    public record Received(GoodsReceiptResponse receipt, boolean created) {
    }

    private final GoodsReceiptRepository grRepository;
    private final DeliveryRepository deliveryRepository;
    private final PurchaseOrderRepository poRepository;
    private final ItemRepository itemRepository;
    private final LotRepository lotRepository;
    private final InventoryService inventoryService;
    private final NumberSequence numberSequence;
    private final BusinessClock businessClock;
    private final ApplicationEventPublisher events;

    public GoodsReceiptService(GoodsReceiptRepository grRepository, DeliveryRepository deliveryRepository,
            PurchaseOrderRepository poRepository, ItemRepository itemRepository, LotRepository lotRepository,
            InventoryService inventoryService, NumberSequence numberSequence, BusinessClock businessClock,
            ApplicationEventPublisher events) {
        this.grRepository = grRepository;
        this.deliveryRepository = deliveryRepository;
        this.poRepository = poRepository;
        this.itemRepository = itemRepository;
        this.lotRepository = lotRepository;
        this.inventoryService = inventoryService;
        this.numberSequence = numberSequence;
        this.businessClock = businessClock;
        this.events = events;
    }

    @Transactional
    public Received receive(GoodsReceiptRequest request) {
        // 1) 납품 행을 잠근다. 같은 deliveryNo의 요청이 동시에 와도 여기서 줄을 서고,
        //    뒤에 온 요청은 아래에서 "이미 입고됨"을 보게 된다.
        Delivery delivery = deliveryRepository.findByDeliveryNoForUpdate(request.deliveryNo())
                .orElseThrow(() -> BusinessException.notFound("납품", request.deliveryNo()));
        Optional<GoodsReceipt> existing = grRepository.findByDeliveryId(delivery.getId());
        if (existing.isPresent()) {
            return replay(existing.get(), delivery, request);
        }

        // 2) 검증을 모두 마친 뒤에 바꾼다.
        if (request.passQty() + request.failQty() != delivery.getQty()) {
            throw new BusinessException(ErrorCode.QTY_MISMATCH,
                    "합격 " + request.passQty() + " + 불합격 " + request.failQty() + "이(가) 납품 수량 "
                            + delivery.getQty() + "과(와) 다릅니다",
                    Map.of("deliveryQty", delivery.getQty()));
        }

        // 3) 발주 → 재고 순서로 잠근다.
        PurchaseOrder po = poRepository.findByIdForUpdate(delivery.getPoId()).orElseThrow();
        Item item = itemRepository.findById(po.getItemId()).orElseThrow();
        Inventory inventory = inventoryService.lock(item.getId());

        // 4) 입고 기록. 번호의 날짜는 업무 시각 기준이다.
        LocalDateTime now = businessClock.now();
        String grNo = numberSequence.next("GR", now.toLocalDate(), 4);
        GoodsReceipt gr = grRepository.save(GoodsReceipt.create(grNo, delivery.getId(), po.getId(),
                request.passQty(), request.failQty(), now));

        // 5) 합격 수량이 있으면 LOT을 만들고 재고를 늘린다. 합격 0건이면 LOT도 재고 이력도 만들지 않는다.
        String lotNo = null;
        Long lotId = null;
        int onHand = inventory.getOnHandQty();
        if (request.passQty() > 0) {
            lotNo = numberSequence.next(item.getShortCode(), now.toLocalDate(), 3);
            StockIn stockIn = inventoryService.receive(inventory, lotNo, po.getSupplierId(), gr.getId(),
                    request.passQty(), now);
            lotId = stockIn.lotId();
            onHand = stockIn.onHandAfter();
        }
        gr.recordStock(lotId, onHand);

        // 6) 납품 ARRIVED, 발주는 합격 수량만 더해 잔량 0이면 RECEIVED, 남으면 PARTIAL.
        delivery.arrive();
        po.receive(request.passQty());

        grRepository.flush();
        poRepository.flush();
        events.publishEvent(new GoodsReceivedEvent(gr.getId(), grNo, delivery.getDeliveryNo(), po.getPoNo(), lotNo,
                item.getItemCode(), request.passQty(), request.failQty(), onHand, now));
        return new Received(new GoodsReceiptResponse(grNo, lotNo, request.passQty(), request.failQty(),
                po.getPoNo(), po.getStatus().name(), onHand), true);
    }

    /**
     * 멱등 재요청(FR-GR-02): 핵심 값(합격·불합격 수량)이 같으면 처음과 같은 본문을 돌려주고, 다르면 409.
     * 어느 쪽이든 아무것도 바꾸지 않는다.
     */
    private Received replay(GoodsReceipt gr, Delivery delivery, GoodsReceiptRequest request) {
        if (!gr.sameAs(request.passQty(), request.failQty())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT,
                    "납품 " + delivery.getDeliveryNo() + "은(는) 이미 다른 수량으로 입고되어 있습니다",
                    Map.of("deliveryNo", delivery.getDeliveryNo(), "passQty", gr.getPassQty(),
                            "failQty", gr.getFailQty()));
        }
        PurchaseOrder po = poRepository.findById(gr.getPoId()).orElseThrow();
        String lotNo = gr.getLotId() == null ? null
                : lotRepository.findById(gr.getLotId()).map(Lot::getLotNo).orElse(null);
        // 발주 상태는 그 뒤로 바뀌었을 수 있다(보충 납품 등). 입고 당시의 상태를 다시 구한다:
        // 이 입고까지 합격한 수량이 발주 수량을 채웠으면 RECEIVED, 아니면 PARTIAL.
        PoStatus statusThen = grRepository.sumPassQtyUpTo(po.getId(), gr.getId()) >= po.getQty()
                ? PoStatus.RECEIVED : PoStatus.PARTIAL;
        return new Received(new GoodsReceiptResponse(gr.getGrNo(), lotNo, gr.getPassQty(), gr.getFailQty(),
                po.getPoNo(), statusThen.name(), gr.getOnHandAfter()), false);
    }
}
