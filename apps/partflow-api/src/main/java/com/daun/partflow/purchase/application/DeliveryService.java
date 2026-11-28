package com.daun.partflow.purchase.application;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.purchase.api.DeliveryRequest;
import com.daun.partflow.purchase.api.DeliveryResponse;
import com.daun.partflow.purchase.domain.Delivery;
import com.daun.partflow.purchase.domain.DeliveryDelayedEvent;
import com.daun.partflow.purchase.domain.PurchaseOrder;
import com.daun.partflow.purchase.domain.TruckDepartedEvent;
import com.daun.partflow.purchase.infra.DeliveryRepository;
import com.daun.partflow.purchase.infra.PurchaseMapper;
import com.daun.partflow.purchase.infra.PurchaseMapper.PoRow;
import com.daun.partflow.purchase.infra.PurchaseOrderRepository;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 납품 등록(FR-DLV-01)과 지연(FR-DLV-02). */
@Service
public class DeliveryService {

    /** created가 false면 멱등 재요청이라 기존 건을 그대로 돌려준 것이다. */
    public record Registered(DeliveryResponse delivery, boolean created) {
    }

    private final DeliveryRepository deliveryRepository;
    private final PurchaseOrderRepository poRepository;
    private final PurchaseMapper purchaseMapper;
    private final ApplicationEventPublisher events;

    public DeliveryService(DeliveryRepository deliveryRepository, PurchaseOrderRepository poRepository,
            PurchaseMapper purchaseMapper, ApplicationEventPublisher events) {
        this.deliveryRepository = deliveryRepository;
        this.poRepository = poRepository;
        this.purchaseMapper = purchaseMapper;
        this.events = events;
    }

    @Transactional
    public Registered register(DeliveryRequest request) {
        // 1) 이미 등록된 번호면 아무것도 바꾸지 않고 판정만 한다.
        Optional<Delivery> existing = deliveryRepository.findByDeliveryNo(request.deliveryNo());
        if (existing.isPresent()) {
            return replay(existing.get(), request);
        }

        // 2) 발주 행을 잠근다. 같은 번호의 요청이 동시에 와도 여기서 줄을 선다.
        PurchaseOrder po = poRepository.findByPoNoForUpdate(request.poNo())
                .orElseThrow(() -> BusinessException.notFound("발주", request.poNo()));
        // 잠금을 기다리는 사이 먼저 온 요청이 등록했을 수 있으므로 다시 확인한다.
        existing = deliveryRepository.findByDeliveryNo(request.deliveryNo());
        if (existing.isPresent()) {
            return replay(existing.get(), request);
        }

        // 3) 검증을 모두 마친 뒤에 상태를 바꾼다. 상태 검증(ACKED·PARTIAL에서만. SHIPPED면 409)이 먼저다.
        po.requireShippable();
        long shippable = po.remainingQty() - deliveryRepository.sumInTransitQty(po.getId());
        if (request.qty() > shippable) {
            throw new BusinessException(ErrorCode.QTY_MISMATCH,
                    "납품 수량 " + request.qty() + "이(가) 출하 가능 잔량 " + shippable + "을(를) 넘습니다",
                    Map.of("qty", request.qty(), "shippableQty", shippable));
        }

        Delivery newDelivery =
                Delivery.ship(request.deliveryNo(), po.getId(), request.qty(), request.shippedAt(), request.eta());
        po.ship();
        Delivery delivery = deliveryRepository.saveAndFlush(newDelivery);
        DeliveryResponse response = response(delivery, po.getPoNo());
        events.publishEvent(new TruckDepartedEvent(delivery.getDeliveryNo(), response.supplierCode(),
                response.itemCode(), delivery.getQty(), delivery.getShippedAt(), delivery.getEta(), response.late()));
        return new Registered(response, true);
    }

    /** 멱등 재요청: 핵심 값(poNo, qty)이 같으면 기존 건을 돌려주고, 다르면 409. 어느 쪽이든 바꾸지 않는다. */
    private Registered replay(Delivery existing, DeliveryRequest request) {
        PurchaseOrder po = poRepository.findById(existing.getPoId()).orElseThrow();
        boolean samePo = po.getPoNo().equals(request.poNo());
        if (!samePo || existing.getQty() != request.qty()) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT,
                    "납품 " + existing.getDeliveryNo() + "은(는) 이미 다른 내용으로 등록되어 있습니다",
                    Map.of("deliveryNo", existing.getDeliveryNo(), "poNo", po.getPoNo(), "qty", existing.getQty()));
        }
        return new Registered(response(existing, po.getPoNo()), false);
    }

    @Transactional
    public DeliveryResponse delay(String deliveryNo, LocalDateTime newEta) {
        Delivery delivery = deliveryRepository.findByDeliveryNoForUpdate(deliveryNo)
                .orElseThrow(() -> BusinessException.notFound("납품", deliveryNo));
        delivery.delay(newEta);
        deliveryRepository.flush();
        PurchaseOrder po = poRepository.findById(delivery.getPoId()).orElseThrow();
        DeliveryResponse response = response(delivery, po.getPoNo());
        events.publishEvent(new DeliveryDelayedEvent(deliveryNo, delivery.getEta(), response.late()));
        return response;
    }

    private DeliveryResponse response(Delivery delivery, String poNo) {
        PoRow po = purchaseMapper.findByPoNo(poNo);
        boolean late = delivery.getEta().isAfter(po.needBy());
        return new DeliveryResponse(delivery.getDeliveryNo(), poNo, po.supplierCode(), po.itemCode(),
                delivery.getQty(), delivery.getShippedAt(), delivery.getEta(), delivery.getStatus().name(), late,
                po.status());
    }
}
