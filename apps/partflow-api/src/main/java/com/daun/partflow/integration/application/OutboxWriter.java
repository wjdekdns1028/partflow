package com.daun.partflow.integration.application;

import com.daun.partflow.integration.domain.InterfaceOutbox;
import com.daun.partflow.integration.domain.OutboxEventType;
import com.daun.partflow.integration.infra.OutboxRepository;
import com.daun.partflow.production.domain.ProductionEvents.CarProduced;
import com.daun.partflow.purchase.domain.PurchaseOrderCanceledEvent;
import com.daun.partflow.purchase.domain.PurchaseOrderSentEvent;
import com.daun.partflow.purchase.infra.PurchaseMapper;
import com.daun.partflow.purchase.infra.PurchaseMapper.PoRow;
import com.daun.partflow.receiving.domain.GoodsReceivedEvent;
import com.daun.partflow.trace.infra.TraceMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outbox 적재(요구사항 4.7). 업무 이벤트를 받아, 그 업무와 <b>같은 트랜잭션</b>으로 전송 대기 행을 저장한다.
 *
 * <p>일반 @EventListener는 이벤트를 낸 쪽의 스레드와 트랜잭션 안에서 바로 실행된다. 그래서 업무가 커밋되면
 * 전송 대기도 반드시 남고, 롤백되면 함께 사라진다(ERP에는 있는데 우리 DB에는 없는 전표가 생기지 않는다).
 * 트랜잭션 없이 불리면 MANDATORY가 막는다. 화면 방송용 리스너(M6)는 반대로 커밋 후에만 실행한다.
 */
@Component
public class OutboxWriter {

    private final OutboxRepository outboxRepository;
    private final PurchaseMapper purchaseMapper;
    private final TraceMapper traceMapper;
    private final ObjectMapper objectMapper;
    private final Clock systemClock;

    public OutboxWriter(OutboxRepository outboxRepository, PurchaseMapper purchaseMapper, TraceMapper traceMapper,
            ObjectMapper objectMapper, Clock systemClock) {
        this.outboxRepository = outboxRepository;
        this.purchaseMapper = purchaseMapper;
        this.traceMapper = traceMapper;
        this.objectMapper = objectMapper;
        this.systemClock = systemClock;
    }

    /** 발주 SENT → 구매오더. 멱등키 PURCHASE_ORDER-{poId} */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(PurchaseOrderSentEvent event) {
        PoRow po = purchaseMapper.findByPoNo(event.poNo());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("poNo", po.poNo());
        payload.put("supplierCode", po.supplierCode());
        payload.put("itemCode", po.itemCode());
        payload.put("qty", po.qty());
        payload.put("unitPrice", po.unitPrice());
        payload.put("amount", po.unitPrice().multiply(BigDecimal.valueOf(po.qty())));
        payload.put("needBy", po.needBy());
        save(OutboxEventType.PURCHASE_ORDER, event.poId(), payload);
    }

    /** SENT였던 발주의 취소 → 구매오더 취소. 멱등키 PURCHASE_ORDER_CANCEL-{poId} */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(PurchaseOrderCanceledEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("poNo", event.poNo());
        save(OutboxEventType.PURCHASE_ORDER_CANCEL, event.poId(), payload);
    }

    /** 입고 → 매입전표(합격 수량 × 단가). 합격 0건이면 보내지 않는다. 멱등키 GOODS_RECEIPT-{grId} */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(GoodsReceivedEvent event) {
        if (event.passQty() <= 0) {
            return;
        }
        PoRow po = purchaseMapper.findByPoNo(event.poNo());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("grNo", event.grNo());
        payload.put("poNo", event.poNo());
        payload.put("supplierCode", po.supplierCode());
        payload.put("itemCode", event.itemCode());
        payload.put("lotNo", event.lotNo());
        payload.put("passQty", event.passQty());
        payload.put("unitPrice", po.unitPrice());
        payload.put("amount", po.unitPrice().multiply(BigDecimal.valueOf(event.passQty())));
        payload.put("receivedAt", event.receivedAt());
        save(OutboxEventType.GOODS_RECEIPT, event.grId(), payload);
    }

    /** 차 생산 → 자재출고 전표(투입 LOT 목록). 멱등키 PRODUCTION_DONE-{vehicleId} */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(CarProduced event) {
        List<Map<String, Object>> materials = traceMapper.findLotsByVehicle(event.vehicleId()).stream()
                .map(lot -> {
                    Map<String, Object> material = new LinkedHashMap<>();
                    material.put("itemCode", lot.itemCode());
                    material.put("lotNo", lot.lotNo());
                    material.put("qty", lot.qty());
                    return material;
                }).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("vin", event.vin());
        payload.put("specCode", event.specCode());
        payload.put("planNo", event.planNo());
        payload.put("producedAt", event.producedAt());
        payload.put("materials", materials);
        save(OutboxEventType.PRODUCTION_DONE, event.vehicleId(), payload);
    }

    private void save(OutboxEventType type, Long aggregateId, Map<String, Object> payload) {
        try {
            outboxRepository.save(InterfaceOutbox.pending(type, aggregateId,
                    objectMapper.writeValueAsString(payload), LocalDateTime.now(systemClock)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Outbox payload를 JSON으로 만들지 못했습니다: " + type, e);
        }
    }
}
