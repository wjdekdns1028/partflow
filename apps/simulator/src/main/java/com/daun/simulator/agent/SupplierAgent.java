package com.daun.simulator.agent;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.Delivery;
import com.daun.simulator.client.PartflowDtos.GoodsReceipt;
import com.daun.simulator.client.PartflowDtos.PurchaseOrder;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;
import com.daun.simulator.engine.SimWorld.SupplierState;
import com.daun.simulator.engine.SimWorld.Transit;

/**
 * 협력사(FR-SIM-11)와 물류·검사(FR-SIM-12).
 *
 * <p>협력사: 매 정각 SENT 발주를 ACK하고 ACK + 준비 시간(+ 지연) 뒤에 출하한다. 공급 중단 중이면 중단이 끝날
 * 때까지 미룬다. PARTIAL 발주에 출하 가능 잔량이 있으면 준비 시간의 절반 뒤에 보충 납품한다.
 *
 * <p>물류·검사: eta에 수량마다 불합격률로 불합격 수량을 정해 입고시킨다.
 *
 * <p>난수는 협력사마다 따로("supplier:SUP-01"), 검사는 "logistics"를 쓴다.
 */
@Component
@Order(2)
public class SupplierAgent implements Agent {

    public static final String MARK_DEFECT_LOT = "HIDDEN_DEFECT_LOT";
    static final String LOGISTICS_RANDOM = "logistics";
    private static final Logger log = LoggerFactory.getLogger(SupplierAgent.class);
    private static final List<String> POLL_STATUSES = List.of("SENT", "PARTIAL");

    private final SimWorld world;

    public SupplierAgent(SimWorld world) {
        this.world = world;
    }

    static String randomName(String supplierCode) {
        return "supplier:" + supplierCode;
    }

    @Override
    public void start(SimContext context) {
        for (SupplierState supplier : world.suppliers().values()) {
            context.schedule(context.now(), "발주 확인 " + supplier.code(), t -> poll(context, supplier, t));
        }
    }

    private void poll(SimContext context, SupplierState supplier, LocalDateTime at) {
        ApiResult<List<PurchaseOrder>> orders = context.api().supplierOrders(at, supplier.code(), POLL_STATUSES);
        if (!orders.ok()) {
            context.error("발주 조회 " + supplier.code(), orders);
        } else {
            for (PurchaseOrder po : orders.body()) {
                if ("SENT".equals(po.status())) {
                    ack(context, supplier, po, at);
                } else if ("PARTIAL".equals(po.status()) && po.shippableQty() > 0
                        && !supplier.shipping().contains(po.poNo())) {
                    // 불합격분 보충: 준비 시간의 절반 뒤
                    scheduleShipment(context, supplier, po.poNo(), po.shippableQty(),
                            ShipmentSchedule.refillAt(at, supplier.profile().prepHours()));
                }
            }
        }
        context.schedule(at.plusHours(1), "발주 확인 " + supplier.code(), t -> poll(context, supplier, t));
    }

    private void ack(SimContext context, SupplierState supplier, PurchaseOrder po, LocalDateTime at) {
        ApiResult<PurchaseOrder> acked = context.api().ack(at, po.poNo());
        if (!acked.ok()) {
            context.error("발주 확인 " + po.poNo(), acked);
            return;
        }
        context.stats().inc(SimStats.ACKS);
        if (po.urgent() || po.late()) {
            world.kpi().urgentOrder();      // 긴급으로 나간 발주(10.2)
        }
        int delayHours = ShipmentSchedule.delayHours(context.random(randomName(supplier.code())), supplier.profile());
        // 긴급 발주는 준비 시간이 절반이다(FR-KPI-01c)
        int prepHours = po.urgent() ? ShipmentSchedule.urgentPrepHours(supplier.profile().prepHours())
                : supplier.profile().prepHours();
        scheduleShipment(context, supplier, po.poNo(), po.qty() - po.receivedQty(),
                ShipmentSchedule.shipAt(at, prepHours, delayHours));
    }

    /** 납품 번호는 여기서 정한다. 출하 작업을 다시 실행해도 같은 번호라 부품다있소가 한 번만 처리한다(멱등키). */
    private void scheduleShipment(SimContext context, SupplierState supplier, String poNo, int qty,
            LocalDateTime shipAt) {
        supplier.shipping().add(poNo);
        String deliveryNo = supplier.nextDeliveryNo();
        context.schedule(shipAt, "출하 " + deliveryNo, t -> ship(context, supplier, poNo, qty, deliveryNo, t));
    }

    private void ship(SimContext context, SupplierState supplier, String poNo, int qty, String deliveryNo,
            LocalDateTime at) {
        LocalDateTime possible = ShipmentSchedule.afterHalt(at, supplier.haltedUntil());
        if (possible.isAfter(at)) {
            context.schedule(possible, "출하 " + deliveryNo, t -> ship(context, supplier, poNo, qty, deliveryNo, t));
            return;
        }
        LocalDateTime eta = at.plusHours(supplier.profile().transitHours());
        ApiResult<Delivery> shipped = context.api().ship(at, deliveryNo, poNo, qty, at, eta);
        if (!shipped.ok()) {
            context.error("납품 등록 %s (%s)".formatted(deliveryNo, poNo), shipped);
            supplier.shipping().remove(poNo);
            return;
        }
        context.stats().inc(SimStats.DELIVERIES);
        String itemCode = shipped.body() == null ? null : shipped.body().itemCode();
        world.inTransit().put(deliveryNo, new Transit(deliveryNo, supplier.code(), poNo, itemCode, qty, eta));
        context.schedule(eta, "입고 " + deliveryNo, t -> receive(context, supplier, deliveryNo, t));
    }

    private void receive(SimContext context, SupplierState supplier, String deliveryNo, LocalDateTime at) {
        Transit transit = world.inTransit().get(deliveryNo);
        if (transit == null) {
            return;
        }
        if (transit.eta().isAfter(at)) {
            // 물류 지연으로 도착이 늦춰졌다
            context.schedule(transit.eta(), "입고 " + deliveryNo, t -> receive(context, supplier, deliveryNo, t));
            return;
        }
        if (transit.failQty() == null) {
            // 한 번만 정한다: 입고 작업을 다시 실행해도 같은 수량이어야 멱등 처리가 된다.
            transit.failQty(ShipmentSchedule.failQty(context.random(LOGISTICS_RANDOM), transit.qty(),
                    supplier.profile().rejectRate()));
        }
        int failQty = transit.failQty();
        ApiResult<GoodsReceipt> received = context.api().receive(at, deliveryNo, transit.qty() - failQty, failQty);
        world.inTransit().remove(deliveryNo);
        supplier.shipping().remove(transit.poNo());
        world.urgentInFlight().values().removeIf(transit.poNo()::equals);
        if (!received.ok()) {
            context.error("입고 " + deliveryNo, received);
            return;
        }
        context.stats().inc(SimStats.RECEIPTS);
        String lotNo = received.body() == null ? null : received.body().lotNo();
        if (lotNo == null) {
            return;     // 전량 불합격이면 LOT이 없다
        }
        supplier.lastLotNo(lotNo);
        world.lotReceived(lotNo, transit.itemCode(), at);
        if (supplier.hiddenDefectPending()) {
            // HIDDEN_DEFECT: 이 LOT이 몰래 불량이다. 부품다있소에는 알리지 않는다.
            supplier.hiddenDefectPending(false);
            world.defectLots().add(lotNo);
            world.mark(at, MARK_DEFECT_LOT, lotNo);
            log.info("숨은 불량 LOT 입고: {} ({}, 가상 시각 {})", lotNo, supplier.code(), at);
        }
    }
}
