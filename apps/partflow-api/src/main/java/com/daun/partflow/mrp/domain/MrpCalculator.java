package com.daun.partflow.mrp.domain;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MRP 계산(FR-MRP-03). DB에 의존하지 않는 순수 클래스다(FR-MRP-04).
 *
 * <p>배치는 입출력만 맡고 계산은 여기서 한다:
 * Step 1이 {@link #aggregate}로 총소요를 모으고, Step 2가 품목마다 {@link #net}으로 네팅한다.
 * {@link #calculate}는 둘을 이어서 한 번에 돌린다.
 */
public final class MrpCalculator {

    /** 부품은 납기 24시간 전까지 들어와 있어야 한다. */
    public static final int NEED_BY_OFFSET_HOURS = 24;

    private MrpCalculator() {
    }

    /**
     * 품목별 총소요와 need_by.
     * 총소요는 모든 계획·BOM 경로의 수량 합이고, need_by는 그 품목을 쓰는 계획 중 가장 이른 납기 − 24시간이다.
     */
    public static List<AggregatedRequirement> aggregate(Collection<GrossRequirement> requirements) {
        Map<Long, Integer> gross = new LinkedHashMap<>();
        Map<Long, LocalDateTime> earliestDue = new LinkedHashMap<>();
        for (GrossRequirement req : requirements) {
            gross.merge(req.itemId(), req.qty(), Math::addExact);
            earliestDue.merge(req.itemId(), req.dueAt(), (a, b) -> a.isBefore(b) ? a : b);
        }
        List<AggregatedRequirement> result = new ArrayList<>();
        gross.forEach((itemId, qty) -> result.add(new AggregatedRequirement(itemId, qty,
                earliestDue.get(itemId).minusHours(NEED_BY_OFFSET_HOURS))));
        return result;
    }

    /**
     * 품목 하나의 네팅.
     * <pre>
     * 순소요 = max(0, 총소요 + 안전재고 − 현재고 − 입고예정)
     * 발주량 = ceil(순소요 / 발주단위) × 발주단위
     * order_by = need_by − 리드타임. 기준 시각보다 이르면 기준 시각으로 바꾸고 late.
     * </pre>
     * 발주량이 0이면 order_by는 비우고 late도 아니다.
     */
    public static MrpLine net(LocalDateTime baseAt, ItemPlanningData item, int grossReq, LocalDateTime needBy) {
        int netReq = Math.max(0, grossReq + item.safetyStock() - item.onHand() - item.scheduledReceipt());
        int plannedQty = roundUpToLot(netReq, item.lotSize());

        LocalDateTime orderBy = null;
        boolean late = false;
        if (plannedQty > 0) {
            orderBy = needBy.minusHours(item.leadTimeHours());
            if (orderBy.isBefore(baseAt)) {
                orderBy = baseAt;
                late = true;
            }
        }
        return new MrpLine(item.itemId(), item.lowLevelCode(), grossReq, item.onHand(), item.scheduledReceipt(),
                item.safetyStock(), netReq, plannedQty, needBy, orderBy, late);
    }

    /** 총소요 집계와 네팅을 이어서 한다. 결과는 LLC 오름차순(같으면 품목 id 순)이다. */
    public static List<MrpLine> calculate(LocalDateTime baseAt, Collection<GrossRequirement> requirements,
            Map<Long, ItemPlanningData> items) {
        List<MrpLine> lines = new ArrayList<>();
        for (AggregatedRequirement agg : aggregate(requirements)) {
            ItemPlanningData item = items.get(agg.itemId());
            if (item == null) {
                throw new IllegalArgumentException("품목 정보가 없는 소요가 있습니다: itemId=" + agg.itemId());
            }
            lines.add(net(baseAt, item, agg.grossReq(), agg.needBy()));
        }
        lines.sort(Comparator.comparingInt(MrpLine::lowLevelCode).thenComparing(MrpLine::itemId));
        return lines;
    }

    private static int roundUpToLot(int qty, int lotSize) {
        if (qty <= 0) {
            return 0;
        }
        int lots = (qty + lotSize - 1) / lotSize;
        return Math.multiplyExact(lots, lotSize);
    }
}
