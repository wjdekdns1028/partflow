package com.daun.simulator.agent;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.Delivery;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;
import com.daun.simulator.engine.SimWorld.SupplierState;
import com.daun.simulator.engine.SimWorld.Transit;

/**
 * 랜덤 사건(5.4, FR-SIM-20). 매일 정해진 시각(기본 12:00)에 굴리고, 제어 API로 수동 발생시킬 수도 있다.
 *
 * <ul>
 * <li>SUPPLIER_HALT: 협력사 한 곳이 24시간 출하를 멈춘다. notices HALT, 끝나면 RESUME
 * <li>LOGISTICS_DELAY: 운송 중인 납품 전부 eta +6시간. 납품마다 delay 호출
 * <li>HIDDEN_DEFECT: 협력사 한 곳의 다음 납품 LOT을 몰래 불량으로 표시. 부품다있소 호출 없음
 * <li>SUPPLIER_RECALL_NOTICE(수동만): 협력사가 LOT 불량을 직접 알린다. quality-issues SUPPLIER_NOTICE
 * </ul>
 */
@Component
@Order(6)
public class EventAgent implements Agent {

    public static final String SUPPLIER_HALT = "SUPPLIER_HALT";
    public static final String LOGISTICS_DELAY = "LOGISTICS_DELAY";
    public static final String HIDDEN_DEFECT = "HIDDEN_DEFECT";
    public static final String SUPPLIER_RECALL_NOTICE = "SUPPLIER_RECALL_NOTICE";

    static final String RANDOM = "events";
    /** 수동 사건에서 협력사를 고를 때 쓴다. 매일 굴리는 난수열과 섞이지 않게 따로 둔다. */
    static final String MANUAL_RANDOM = "events:manual";
    private static final Logger log = LoggerFactory.getLogger(EventAgent.class);

    /** 수동 사건의 결과. */
    public record Injected(String type, String supplierCode, String lotNo, LocalDateTime simTime) {
    }

    private final SimProperties.Events events;
    private final SimWorld world;

    public EventAgent(SimProperties properties, SimWorld world) {
        this.events = properties.events();
        this.world = world;
    }

    @Override
    public void start(SimContext context) {
        LocalDateTime first = context.now().toLocalDate().atTime(events.rollHour(), 0);
        if (first.isBefore(context.now())) {
            first = first.plusDays(1);
        }
        context.schedule(first, "사건 굴리기", t -> roll(context, t));
    }

    /** 난수는 사건이 나든 안 나든 매일 같은 횟수를 쓴다. 확률 설정을 바꿔도 다른 날의 결과가 흔들리지 않는다. */
    private void roll(SimContext context, LocalDateTime at) {
        Random random = context.random(RANDOM);
        List<String> codes = new ArrayList<>(world.suppliers().keySet());
        boolean halt = random.nextDouble() < events.haltRate();
        String haltSupplier = codes.get(random.nextInt(codes.size()));
        boolean logisticsDelay = random.nextDouble() < events.logisticsDelayRate();
        boolean hiddenDefect = random.nextDouble() < events.hiddenDefectRate();
        String defectSupplier = codes.get(random.nextInt(codes.size()));

        if (halt) {
            context.schedule(at, "공급 중단 " + haltSupplier, t -> halt(context, t, haltSupplier));
        }
        if (logisticsDelay) {
            logisticsDelay(context, at);
        }
        if (hiddenDefect) {
            hiddenDefect(context, at, defectSupplier);
        }
        context.schedule(at.plusDays(1), "사건 굴리기", t -> roll(context, t));
    }

    /** 수동 발생(POST /sim/events). 엔진의 between 안에서 부른다. */
    public Injected inject(SimContext context, String type, String supplierCode, String lotNo) {
        if (type == null) {
            throw new IllegalArgumentException("type이 필요합니다");
        }
        LocalDateTime at = context.now();
        switch (type) {
            case SUPPLIER_HALT -> {
                String code = supplierOrRandom(context, supplierCode);
                halt(context, at, code);
                return new Injected(type, code, null, at);
            }
            case LOGISTICS_DELAY -> {
                logisticsDelay(context, at);
                return new Injected(type, null, null, at);
            }
            case HIDDEN_DEFECT -> {
                String code = supplierOrRandom(context, supplierCode);
                hiddenDefect(context, at, code);
                return new Injected(type, code, null, at);
            }
            case SUPPLIER_RECALL_NOTICE -> {
                return recallNotice(context, at, supplierCode, lotNo);
            }
            default -> throw new IllegalArgumentException("모르는 사건입니다: " + type + " (SUPPLIER_HALT, "
                    + "LOGISTICS_DELAY, HIDDEN_DEFECT, SUPPLIER_RECALL_NOTICE)");
        }
    }

    private String supplierOrRandom(SimContext context, String supplierCode) {
        if (supplierCode == null || supplierCode.isBlank()) {
            List<String> codes = new ArrayList<>(world.suppliers().keySet());
            return codes.get(context.random(MANUAL_RANDOM).nextInt(codes.size()));
        }
        if (world.supplier(supplierCode) == null) {
            throw new IllegalArgumentException("모르는 협력사입니다: " + supplierCode);
        }
        return supplierCode;
    }

    /** 중단 중에 다시 걸리면 끝나는 시각이 지금부터 다시 계산된다(연장). */
    private void halt(SimContext context, LocalDateTime at, String supplierCode) {
        SupplierState supplier = world.supplier(supplierCode);
        LocalDateTime until = at.plusHours(events.haltHours());
        supplier.haltUntil(until);
        ApiResult<Void> result = context.api().notice(at, supplierCode, "HALT", at, until,
                "%d시간 출하 중단".formatted(events.haltHours()));
        if (!result.ok()) {
            context.error("공급 중단 통보 " + supplierCode, result);
        }
        context.stats().inc(SimStats.HALTS);
        world.mark(at, SUPPLIER_HALT, supplierCode);
        log.info("공급 중단: {} ({} ~ {})", supplierCode, at, until);
        context.schedule(until, "공급 재개 " + supplierCode, t -> resume(context, t, supplierCode, until));
    }

    private void resume(SimContext context, LocalDateTime at, String supplierCode, LocalDateTime until) {
        SupplierState supplier = world.supplier(supplierCode);
        if (!until.equals(supplier.haltedUntil())) {
            return;     // 그사이 중단이 연장됐다. 연장된 쪽의 재개 작업이 처리한다
        }
        ApiResult<Void> result = context.api().notice(at, supplierCode, "RESUME", at, null, "출하 재개");
        if (!result.ok()) {
            context.error("공급 재개 통보 " + supplierCode, result);
        }
        supplier.haltUntil(null);
    }

    /** 납품마다 작업을 따로 잡는다(한 작업이 호출 하나만 하게). 새 eta는 여기서 정해 둔다. */
    private void logisticsDelay(SimContext context, LocalDateTime at) {
        context.stats().inc(SimStats.LOGISTICS_DELAYS);
        world.mark(at, LOGISTICS_DELAY, world.inTransit().size() + "건");
        for (Transit transit : List.copyOf(world.inTransit().values())) {
            LocalDateTime newEta = transit.eta().plusHours(events.logisticsDelayHours());
            context.schedule(at, "납품 지연 " + transit.deliveryNo(),
                    t -> delay(context, t, transit.deliveryNo(), newEta));
        }
    }

    private void delay(SimContext context, LocalDateTime at, String deliveryNo, LocalDateTime newEta) {
        Transit transit = world.inTransit().get(deliveryNo);
        if (transit == null) {
            return;     // 그사이 도착했다
        }
        ApiResult<Delivery> result = context.api().delay(at, deliveryNo, newEta);
        if (!result.ok()) {
            context.error("납품 지연 " + deliveryNo, result);
            return;
        }
        transit.eta(newEta);
    }

    private void hiddenDefect(SimContext context, LocalDateTime at, String supplierCode) {
        world.supplier(supplierCode).hiddenDefectPending(true);
        context.stats().inc(SimStats.HIDDEN_DEFECTS);
        world.mark(at, HIDDEN_DEFECT, supplierCode);
        log.info("숨은 불량: {}의 다음 납품 LOT (가상 시각 {})", supplierCode, at);
    }

    /** lotNo가 없으면 그 협력사가 마지막으로 납품한 LOT이다. */
    private Injected recallNotice(SimContext context, LocalDateTime at, String supplierCode, String lotNo) {
        String lot = lotNo;
        if (lot == null || lot.isBlank()) {
            if (supplierCode == null || world.supplier(supplierCode) == null) {
                throw new IllegalArgumentException("lotNo나 supplierCode가 필요합니다");
            }
            lot = world.supplier(supplierCode).lastLotNo();
            if (lot == null) {
                throw new IllegalArgumentException(supplierCode + "가 아직 납품한 LOT이 없습니다");
            }
        }
        ApiResult<Void> result = context.api().registerIssue(at, lot, "SUPPLIER_NOTICE", "협력사 불량 통보");
        if (!result.ok() && !result.hasError("ISSUE_ALREADY_OPEN")) {
            // 사람이 넣은 값이 틀린 경우다. 부른 쪽에 바로 알리고 errorCount에는 세지 않는다.
            throw new IllegalArgumentException("불량 통보 실패: HTTP %d %s %s".formatted(result.status(),
                    result.errorCode(), result.errorMessage()));
        }
        world.mark(at, SUPPLIER_RECALL_NOTICE, lot);
        if (result.ok()) {
            SimWorld.LotInfo info = world.lot(lot);
            world.issue(at, lot, info == null ? null : info.itemCode());
        }
        return new Injected(SUPPLIER_RECALL_NOTICE, supplierCode, lot, at);
    }
}
