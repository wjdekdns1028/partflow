package com.daun.partflow.world.application;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.clock.domain.ClockTickedEvent;
import com.daun.partflow.integration.domain.ErpEvents;
import com.daun.partflow.production.domain.ProductionEvents.CarProduced;
import com.daun.partflow.production.domain.ProductionEvents.LineResumed;
import com.daun.partflow.production.domain.ProductionEvents.LineStopped;
import com.daun.partflow.purchase.domain.DeliveryDelayedEvent;
import com.daun.partflow.purchase.domain.PurchaseOrderSentEvent;
import com.daun.partflow.purchase.domain.SupplierNoticeEvent;
import com.daun.partflow.purchase.domain.TruckDepartedEvent;
import com.daun.partflow.quality.domain.QualityEvents;
import com.daun.partflow.receiving.domain.GoodsReceivedEvent;
import com.daun.partflow.world.api.KpiRequest;
import com.daun.partflow.world.domain.WorldEvent;

/**
 * 앱 내부 이벤트를 3D 월드로 방송한다(요구사항 6.4, 6.5).
 *
 * <p>모든 리스너는 AFTER_COMMIT이다. 업무 트랜잭션이 커밋된 뒤에만 실행되므로 롤백된 요청은 아무것도 내지 않는다.
 * Outbox 적재({@code OutboxWriter})는 반대로 같은 트랜잭션 안에서 실행된다.
 *
 * <p>방송에 실패해도 예외를 밖으로 내지 않는다. 업무는 이미 커밋됐고, 놓친 이벤트는 3D가 재연결 때 스냅샷으로 복구한다.
 */
@Component
public class WorldEventBroadcaster {

    public static final String TOPIC = "/topic/world";

    private static final Logger log = LoggerFactory.getLogger(WorldEventBroadcaster.class);

    private final SimpMessageSendingOperations messaging;
    private final BusinessClock businessClock;

    public WorldEventBroadcaster(SimpMessageSendingOperations messaging, BusinessClock businessClock) {
        this.messaging = messaging;
        this.businessClock = businessClock;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ClockTickedEvent event) {
        broadcast("CLOCK", payload("simTime", event.simTime(), "speed", event.speed()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(PurchaseOrderSentEvent event) {
        broadcast("PO_SENT", payload(
                "poNo", event.poNo(),
                "supplierCode", event.supplierCode(),
                "itemCode", event.itemCode(),
                "qty", event.qty(),
                "needBy", event.needBy()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(TruckDepartedEvent event) {
        broadcast("TRUCK_DEPARTED", payload(
                "deliveryNo", event.deliveryNo(),
                "supplierCode", event.supplierCode(),
                "itemCode", event.itemCode(),
                "qty", event.qty(),
                "shippedAt", event.shippedAt(),
                "eta", event.eta(),
                "late", event.late()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(DeliveryDelayedEvent event) {
        broadcast("DELIVERY_DELAYED", payload(
                "deliveryNo", event.deliveryNo(),
                "eta", event.eta(),
                "late", event.late()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(GoodsReceivedEvent event) {
        broadcast("GOODS_RECEIVED", payload(
                "grNo", event.grNo(),
                "deliveryNo", event.deliveryNo(),
                "lotNo", event.lotNo(),
                "itemCode", event.itemCode(),
                "passQty", event.passQty(),
                "failQty", event.failQty(),
                "onHandQty", event.onHandQty()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(CarProduced event) {
        broadcast("CAR_PRODUCED", payload(
                "vin", event.vin(),
                "seq", event.seq(),
                "specCode", event.specCode(),
                "planNo", event.planNo(),
                "producedAt", event.producedAt(),
                "recall", event.recall()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(LineStopped event) {
        broadcast("LINE_STOPPED", payload("reason", event.reason(), "missing", event.missing()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(LineResumed event) {
        broadcast("LINE_RESUMED", payload());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(QualityEvents.IssueOpened event) {
        broadcast("QUALITY_ISSUE", payload(
                "issueNo", event.issueNo(),
                "lotNo", event.lotNo(),
                "supplierCode", event.supplierCode(),
                "source", event.source(),
                "affectedCount", event.affectedCount(),
                "affectedVins", event.affectedVins()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(QualityEvents.IssueClosed event) {
        broadcast("QUALITY_ISSUE_CLOSED", payload(
                "issueNo", event.issueNo(),
                "lotNo", event.lotNo(),
                "disposition", event.disposition(),
                "affectedVins", event.affectedVins()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(QualityEvents.Suspect event) {
        broadcast("QUALITY_SUSPECT", payload(
                "lotNo", event.lotNo(),
                "supplierCode", event.supplierCode(),
                "claimCount", event.claimCount()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(SupplierNoticeEvent event) {
        broadcast("SUPPLIER_NOTICE", payload(
                "supplierCode", event.supplierCode(),
                "type", event.type(),
                "fromAt", event.fromAt(),
                "toAt", event.toAt()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ErpEvents.Sent event) {
        broadcast("ERP_SENT", payload(
                "outboxId", event.outboxId(),
                "eventType", event.eventType(),
                "idempotencyKey", event.idempotencyKey()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ErpEvents.Failed event) {
        broadcast("ERP_FAILED", payload(
                "outboxId", event.outboxId(),
                "eventType", event.eventType(),
                "retryCount", event.retryCount(),
                "lastError", event.lastError()));
    }

    /** 실적(FR-KPI-12). 트랜잭션 없이 받은 값을 바로 방송한다. */
    public void kpi(KpiRequest kpi) {
        broadcast("KPI", payload(
                "mode", kpi.mode(),
                "seed", kpi.seed(),
                "revenue", kpi.revenue(),
                "lineStopHours", kpi.lineStopHours(),
                "avgInventoryValue", kpi.avgInventoryValue(),
                "recallCount", kpi.recallCount(),
                "profit", kpi.profit()));
    }

    private void broadcast(String type, Map<String, Object> payload) {
        try {
            messaging.convertAndSend(TOPIC,
                    new WorldEvent(UUID.randomUUID().toString(), type, businessClock.now(), payload));
        } catch (RuntimeException e) {
            log.error("이벤트 방송 실패: type={}, payload={}", type, payload, e);
        }
    }

    /** 이름과 값을 번갈아 받아 순서를 지키는 맵으로 만든다. 값은 null일 수 있다(toAt 등). */
    private static Map<String, Object> payload(Object... namesAndValues) {
        Map<String, Object> payload = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            payload.put((String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return payload;
    }
}
