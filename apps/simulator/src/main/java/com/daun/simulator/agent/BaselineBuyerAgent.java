package com.daun.simulator.agent;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.BomNode;
import com.daun.simulator.client.PartflowDtos.PurchaseOrder;
import com.daun.simulator.client.PartflowDtos.Usage;
import com.daun.simulator.config.MeasureProperties;
import com.daun.simulator.config.MeasureProperties.Mode;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimWorld;

/**
 * 기준 방식의 구매 담당자(요구사항 10.1, FR-KPI-01b·01c). BASELINE 모드에서만 일한다.
 *
 * <p>정기 발주: 시작 시각에 한 번, 이후 매주 월요일 06:00에 품목마다 지난주 사용량 × 배수를 발주한다.
 * 재고는 보지 않는다(엑셀에 지난주 사용량만 적어 두고 그만큼 시키는 방식). 첫 발주는 지난주가 없으므로
 * 가정한 생산 대수 × 대당 소요량을 쓴다.
 *
 * <p>긴급 발주: 라인이 부품 부족으로 멈추면 부족한 품목을 다음 정기 발주까지 버틸 만큼만 급히 시킨다.
 *
 * <p>난수를 쓰지 않는다. 발주는 수동 발주 API(CREATED)와 전송 API로 낸다. 호출 하나가 작업 하나다.
 */
@Component
@Order(6)
public class BaselineBuyerAgent implements Agent {

    public static final String MARK_ORDER = "BASELINE_ORDER";
    public static final String MARK_URGENT = "URGENT_ORDER";
    private static final Logger log = LoggerFactory.getLogger(BaselineBuyerAgent.class);

    private final SimProperties properties;
    private final MeasureProperties measure;
    private final SimWorld world;
    /** 직전 정기 발주가 기준으로 삼은 주간 사용량(품목 → 수량). */
    private final Map<String, Double> weeklyUsage = new LinkedHashMap<>();
    private LocalDateTime nextRegular;

    public BaselineBuyerAgent(SimProperties properties, MeasureProperties measure, SimWorld world) {
        this.properties = properties;
        this.measure = measure;
        this.world = world;
    }

    @Override
    public void start(SimContext context) {
        weeklyUsage.clear();
        nextRegular = null;
        if (measure.mode() != Mode.BASELINE) {
            return;
        }
        world.shortageListener(this::onShortage);
        LocalDateTime at = context.now();
        nextRegular = nextMonday(at);
        context.schedule(at, "첫 정기 발주", t -> first(context, t));
        context.schedule(nextRegular, "정기 발주", t -> weekly(context, t));
    }

    /** 그 시각 뒤의 첫 월요일 06:00(가동 시작 시각). */
    public static LocalDateTime nextMonday(LocalDateTime at) {
        LocalDateTime monday = at.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).atTime(6, 0);
        return monday.isAfter(at) ? monday : monday.plusWeeks(1);
    }

    /** 첫 발주: 가정한 하루 생산 대수 × 7일 × 대당 소요량. */
    private void first(SimContext context, LocalDateTime at) {
        Map<String, Double> usage = new LinkedHashMap<>();
        MeasureProperties.Baseline baseline = measure.baseline();
        addSpecUsage(context, usage, properties.dealer().stdSpec(), baseline.firstDailyStd() * 7);
        addSpecUsage(context, usage, properties.dealer().prmSpec(), baseline.firstDailyPrm() * 7);
        placeRegular(context, at, usage);
    }

    private void addSpecUsage(SimContext context, Map<String, Double> usage, String specCode, double vehicles) {
        ApiResult<BomNode> bom = context.api().explode(measure.baseline().rootItem(), specCode);
        if (!bom.ok()) {
            context.error("BOM 정전개 " + specCode, bom);
            return;
        }
        Map<String, Long> perVehicle = new LinkedHashMap<>();
        collectLeaves(bom.body(), perVehicle);
        perVehicle.forEach((itemCode, qty) -> usage.merge(itemCode, qty * vehicles, Double::sum));
    }

    /** 하위가 없는 노드(구매 부품)의 누적 수량을 품목별로 더한다. */
    static void collectLeaves(BomNode node, Map<String, Long> perVehicle) {
        if (node.children() == null || node.children().isEmpty()) {
            perVehicle.merge(node.itemCode(), node.totalQty(), Long::sum);
            return;
        }
        node.children().forEach(child -> collectLeaves(child, perVehicle));
    }

    private void weekly(SimContext context, LocalDateTime at) {
        ApiResult<List<Usage>> used = context.api().usage(at.minusDays(7), at);
        if (!used.ok()) {
            context.error("사용량 조회", used);
        } else {
            Map<String, Double> usage = new LinkedHashMap<>();
            used.body().forEach(u -> usage.put(u.itemCode(), (double) u.qty()));
            placeRegular(context, at, usage);
        }
        nextRegular = at.plusWeeks(1);
        context.schedule(nextRegular, "정기 발주", t -> weekly(context, t));
    }

    private void placeRegular(SimContext context, LocalDateTime at, Map<String, Double> usage) {
        weeklyUsage.clear();
        weeklyUsage.putAll(usage);
        usage.forEach((itemCode, used) -> {
            int qty = regularQty(used, measure.baseline().orderFactor());
            if (qty > 0) {
                LocalDateTime needBy = at.plusHours(measure.baseline().needByHours());
                context.schedule(at, "정기 발주 " + itemCode, t -> create(context, t, itemCode, qty, needBy, false));
            }
        });
    }

    /** 정기 발주량 = ⌈지난주 사용량 × 배수⌉. */
    public static int regularQty(double weeklyUsage, double orderFactor) {
        return (int) Math.ceil(weeklyUsage * orderFactor - 1e-9);
    }

    /** 긴급 발주량 = ⌈주간 사용량 ÷ 7 × 다음 정기 발주까지 남은 일수(올림, 최소 1)⌉. */
    public static int urgentQty(double weeklyUsage, LocalDateTime at, LocalDateTime nextRegular) {
        long hours = Math.max(0, Duration.between(at, nextRegular).toHours());
        long days = Math.max(1, (hours + 23) / 24);
        return (int) Math.ceil(weeklyUsage / 7 * days - 1e-9);
    }

    /** 라인이 부품 부족으로 생산을 못 할 때마다 불린다. 같은 품목의 긴급 발주가 오는 중이면 또 내지 않는다. */
    private void onShortage(SimContext context, LocalDateTime at, List<String> itemCodes) {
        for (String itemCode : itemCodes) {
            if (world.urgentInFlight().containsKey(itemCode)) {
                continue;
            }
            int qty = urgentQty(weeklyUsage.getOrDefault(itemCode, 0.0), at, nextRegular);
            if (qty <= 0) {
                continue;
            }
            world.urgentInFlight().put(itemCode, "");
            context.schedule(at, "긴급 발주 " + itemCode, t -> create(context, t, itemCode, qty, t, true));
        }
    }

    private void create(SimContext context, LocalDateTime at, String itemCode, int qty, LocalDateTime needBy,
            boolean urgent) {
        ApiResult<PurchaseOrder> created = context.api().createOrder(at, itemCode, qty, needBy, urgent);
        if (!created.ok()) {
            context.error("%s 발주 %s %d개".formatted(urgent ? "긴급" : "정기", itemCode, qty), created);
            if (urgent) {
                world.urgentInFlight().remove(itemCode);
            }
            return;
        }
        String poNo = created.body().poNo();
        if (urgent) {
            world.urgentInFlight().put(itemCode, poNo);
            log.info("긴급 발주: {} {}개 ({}, 가상 시각 {})", itemCode, qty, poNo, at);
        }
        world.mark(at, urgent ? MARK_URGENT : MARK_ORDER, "%s %d".formatted(itemCode, qty));
        context.schedule(at, "발주 전송 " + poNo, t -> send(context, t, poNo));
    }

    private void send(SimContext context, LocalDateTime at, String poNo) {
        ApiResult<PurchaseOrder> sent = context.api().sendOrder(at, poNo);
        if (!sent.ok()) {
            context.error("발주 전송 " + poNo, sent);
        }
    }
}
