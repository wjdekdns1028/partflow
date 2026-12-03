package com.daun.partflow.purchase.application;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.common.sequence.NumberSequence;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.domain.ItemSupplier;
import com.daun.partflow.master.domain.ProcurementType;
import com.daun.partflow.master.domain.Supplier;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.master.infra.ItemSupplierRepository;
import com.daun.partflow.master.infra.SupplierRepository;
import com.daun.partflow.purchase.api.PurchaseOrderRequest;
import com.daun.partflow.purchase.api.PurchaseOrderResponse;
import com.daun.partflow.purchase.domain.PoStatus;
import com.daun.partflow.purchase.domain.PurchaseOrder;
import com.daun.partflow.purchase.infra.PurchaseMapper;
import com.daun.partflow.purchase.infra.PurchaseMapper.PoRow;
import com.daun.partflow.purchase.infra.PurchaseOrderRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 발주 등록·전송·확인·취소와 조회(FR-PO-01~05). */
@Service
@Transactional(readOnly = true)
public class PurchaseOrderService {

    private final PurchaseOrderRepository poRepository;
    private final PurchaseMapper purchaseMapper;
    private final ItemRepository itemRepository;
    private final SupplierRepository supplierRepository;
    private final ItemSupplierRepository itemSupplierRepository;
    private final NumberSequence numberSequence;
    private final BusinessClock businessClock;
    private final ApplicationEventPublisher events;

    public PurchaseOrderService(PurchaseOrderRepository poRepository, PurchaseMapper purchaseMapper,
            ItemRepository itemRepository, SupplierRepository supplierRepository,
            ItemSupplierRepository itemSupplierRepository, NumberSequence numberSequence,
            BusinessClock businessClock, ApplicationEventPublisher events) {
        this.poRepository = poRepository;
        this.purchaseMapper = purchaseMapper;
        this.itemRepository = itemRepository;
        this.supplierRepository = supplierRepository;
        this.itemSupplierRepository = itemSupplierRepository;
        this.numberSequence = numberSequence;
        this.businessClock = businessClock;
        this.events = events;
    }

    /**
     * 수동 발주(FR-PO-03): 기본 협력사와 그 단가로 CREATED 발주를 만든다.
     * order_by와 late는 MRP와 같은 규칙이다(need_by − 리드타임, 이미 지났으면 현재 시각 + late).
     */
    @Transactional
    public PurchaseOrderResponse createManual(PurchaseOrderRequest request) {
        Item item = itemRepository.findByItemCode(request.itemCode())
                .orElseThrow(() -> BusinessException.notFound("품목", request.itemCode()));
        if (!item.isActive()) {
            throw new BusinessException(ErrorCode.ITEM_INACTIVE, ErrorCode.ITEM_INACTIVE.defaultMessage(),
                    Map.of("itemCode", item.getItemCode()));
        }
        ItemSupplier price = orderablePrice(item);

        LocalDateTime now = businessClock.now();
        LocalDateTime orderBy = request.needBy().minusHours(item.getLeadTimeHours());
        boolean late = orderBy.isBefore(now);
        if (late) {
            orderBy = now;
        }
        String poNo = numberSequence.next("PO", now.toLocalDate(), 4);
        PurchaseOrder po = poRepository.saveAndFlush(PurchaseOrder.createManual(poNo, price.getSupplierId(),
                item.getId(), request.qty(), price.getUnitPrice(), orderBy, request.needBy(), late,
                request.urgent()));
        return response(po.getPoNo());
    }

    /** BUY 품목이고 기본 협력사와 그 협력사의 단가가 있어야 발주할 수 있다. 데이터 상태 문제라 409다. */
    private ItemSupplier orderablePrice(Item item) {
        String reason = null;
        Optional<ItemSupplier> price = Optional.empty();
        if (item.getProcurementType() != ProcurementType.BUY) {
            reason = "구매(BUY) 품목이 아닙니다";
        } else if (item.getDefaultSupplierId() == null) {
            reason = "기본 협력사가 없습니다";
        } else {
            price = itemSupplierRepository.findByItemIdAndSupplierId(item.getId(), item.getDefaultSupplierId());
            if (price.isEmpty()) {
                reason = "기본 협력사의 단가가 없습니다";
            }
        }
        if (reason != null) {
            throw new BusinessException(ErrorCode.ITEM_NOT_ORDERABLE,
                    ErrorCode.ITEM_NOT_ORDERABLE.defaultMessage() + ": " + reason,
                    Map.of("itemCode", item.getItemCode(), "reason", reason));
        }
        return price.get();
    }

    /** CREATED → SENT (FR-PO-04). Outbox 적재(M5)와 PO_SENT 방송(M6)은 이벤트에 붙는다. */
    @Transactional
    public PurchaseOrderResponse send(String poNo) {
        PurchaseOrder po = lock(poNo);
        po.send();
        poRepository.flush();
        PoRow row = purchaseMapper.findByPoNo(poNo);
        events.publishEvent(po.sentEvent(row.supplierCode(), row.itemCode()));
        return PurchaseOrderResponse.of(row);
    }

    /** SENT → ACKED (FR-PO-02). */
    @Transactional
    public PurchaseOrderResponse ack(String poNo) {
        lock(poNo).ack();
        poRepository.flush();
        return response(poNo);
    }

    /** CREATED·SENT → CANCELED (FR-PO-05). SENT였으면 ERP에 알릴 이벤트를 발행한다. */
    @Transactional
    public PurchaseOrderResponse cancel(String poNo) {
        var canceled = lock(poNo).cancel();
        poRepository.flush();
        canceled.ifPresent(events::publishEvent);
        return response(poNo);
    }

    public PageResponse<PurchaseOrderResponse> list(String supplierCode, List<PoStatus> statuses, String itemCode,
            int page, int size) {
        Long supplierId = supplierCode == null ? null : supplierRepository.findBySupplierCode(supplierCode)
                .map(Supplier::getId).orElseThrow(() -> BusinessException.notFound("협력사", supplierCode));
        Long itemId = itemCode == null || itemCode.isBlank() ? null : itemRepository.findByItemCode(itemCode)
                .map(Item::getId).orElseThrow(() -> BusinessException.notFound("품목", itemCode));
        List<String> statusNames = statuses == null ? List.of() : statuses.stream().map(Enum::name).toList();

        int pageSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
        int pageNo = Math.max(page, 0);
        long total = purchaseMapper.countOrders(supplierId, statusNames, itemId);
        List<PurchaseOrderResponse> content = purchaseMapper
                .findOrders(supplierId, statusNames, itemId, (long) pageNo * pageSize, pageSize)
                .stream().map(PurchaseOrderResponse::of).toList();
        return new PageResponse<>(content, pageNo, pageSize, total, (int) Math.ceil((double) total / pageSize));
    }

    private PurchaseOrder lock(String poNo) {
        return poRepository.findByPoNoForUpdate(poNo).orElseThrow(() -> BusinessException.notFound("발주", poNo));
    }

    private PurchaseOrderResponse response(String poNo) {
        return PurchaseOrderResponse.of(purchaseMapper.findByPoNo(poNo));
    }
}
