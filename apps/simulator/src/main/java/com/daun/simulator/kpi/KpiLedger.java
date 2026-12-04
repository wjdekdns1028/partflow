package com.daun.simulator.kpi;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.daun.simulator.config.MeasureProperties.Economics;
import com.daun.simulator.config.SimProperties;

/**
 * KPI 장부(요구사항 10.2). 에이전트가 일어난 일을 알려 주면 누적 값을 계산한다.
 * 부품다있소를 부르지 않는 순수 계산이다. 엔진의 잠금 안에서만 쓴다.
 */
public class KpiLedger {

    private static final double DAYS_PER_YEAR = 365.0;

    private static final class PlanProgress {
        final int qty;
        final LocalDateTime dueAt;
        int produced;
        LocalDateTime completedAt;

        PlanProgress(int qty, LocalDateTime dueAt) {
            this.qty = qty;
            this.dueAt = dueAt;
        }
    }

    private final Economics economics;
    private final SimProperties.Line line;
    private final String stdSpec;
    private final String prmSpec;
    private final LocalDateTime start;
    private final Map<String, PlanProgress> plans = new LinkedHashMap<>();
    private final List<KpiPoint> series = new ArrayList<>();

    private int producedStd;
    private int producedPrm;
    /** 끝난 정지 구간의 합(분). */
    private long stoppedMinutes;
    /** 지금 멈춰 있으면 멈춘 시각. */
    private LocalDateTime stoppedSince;
    private long inventorySum;
    private int inventorySamples;
    private int urgentOrders;
    private int recallVehicles;
    private int recallIssues;

    public KpiLedger(Economics economics, SimProperties.Line line, String stdSpec, String prmSpec,
            LocalDateTime start) {
        this.economics = economics;
        this.line = line;
        this.stdSpec = stdSpec;
        this.prmSpec = prmSpec;
        this.start = start;
    }

    public void planCreated(String planNo, int qty, LocalDateTime dueAt) {
        plans.put(planNo, new PlanProgress(qty, dueAt));
    }

    public void produced(LocalDateTime at, String specCode, String planNo) {
        if (prmSpec.equals(specCode)) {
            producedPrm++;
        } else {
            producedStd++;
        }
        PlanProgress plan = planNo == null ? null : plans.get(planNo);
        if (plan != null && ++plan.produced == plan.qty) {
            plan.completedAt = at;
        }
    }

    /** 이미 멈춰 있으면 무시한다. */
    public void lineStopped(LocalDateTime at) {
        if (stoppedSince == null) {
            stoppedSince = at;
        }
    }

    public void lineResumed(LocalDateTime at) {
        if (stoppedSince != null) {
            stoppedMinutes += operatingMinutes(stoppedSince, at);
            stoppedSince = null;
        }
    }

    /** 긴급으로 나간 발주 한 건. */
    public void urgentOrder() {
        urgentOrders++;
    }

    /** 리콜 대상 차 수와 품질 이슈 수(지금까지의 전체 값으로 바꾼다). */
    public void recall(int vehicles, int issues) {
        recallVehicles = vehicles;
        recallIssues = issues;
    }

    /** 가상 정각의 재고 금액을 표본으로 넣고, 그 시각의 누적 KPI를 시계열에 쌓는다. */
    public KpiPoint sample(LocalDateTime at, long inventoryValue) {
        inventorySum += inventoryValue;
        inventorySamples++;
        KpiPoint point = current(at);
        series.add(point);
        return point;
    }

    public List<KpiPoint> series() {
        return series;
    }

    /** 그 시각까지의 누적 KPI. */
    public KpiPoint current(LocalDateTime at) {
        long revenue = producedStd * economics.stdPrice() + producedPrm * economics.prmPrice();
        long contribution = producedStd * economics.stdContribution() + producedPrm * economics.prmContribution();

        long minutes = stoppedMinutes + (stoppedSince == null ? 0 : operatingMinutes(stoppedSince, at));
        double stopHours = minutes / 60.0;
        double lostVehicles = stopHours * 60.0 / line.taktMinutes();
        // 참고용 환산: STD와 PRM의 3:1 가중 평균 공헌이익
        double avgContribution = (3 * economics.stdContribution() + economics.prmContribution()) / 4.0;
        long lostContribution = Math.round(lostVehicles * avgContribution);

        int due = 0;
        int onTime = 0;
        for (PlanProgress plan : plans.values()) {
            if (plan.dueAt.isAfter(at)) {
                continue;
            }
            due++;
            if (plan.completedAt != null && !plan.completedAt.isAfter(plan.dueAt)) {
                onTime++;
            }
        }

        long avgInventory = inventorySamples == 0 ? 0 : Math.round((double) inventorySum / inventorySamples);
        double days = Duration.between(start, at).toMinutes() / (60.0 * 24);
        long fixedLoss = Math.round(stopHours * economics.lineStopLossPerHour());
        long holding = Math.round(avgInventory * economics.holdingRate() * days / DAYS_PER_YEAR);
        long urgentCost = urgentOrders * economics.urgentOrderCost();
        long recallCost = recallVehicles * economics.recallCostPerVehicle();
        long profit = contribution - fixedLoss - holding - urgentCost - recallCost;

        return new KpiPoint(at, producedStd, producedPrm, revenue, contribution, stopHours, lostVehicles,
                lostContribution, due, onTime, due == 0 ? null : (double) onTime / due, avgInventory, urgentOrders,
                recallVehicles, recallIssues, fixedLoss, holding, urgentCost, recallCost, profit);
    }

    /** from~to 가운데 가동 시간(startHour 이상 endHour 미만)과 겹치는 분. */
    long operatingMinutes(LocalDateTime from, LocalDateTime to) {
        if (!to.isAfter(from)) {
            return 0;
        }
        long total = 0;
        for (LocalDate day = from.toLocalDate(); !day.isAfter(to.toLocalDate()); day = day.plusDays(1)) {
            LocalDateTime open = day.atTime(line.startHour(), 0);
            LocalDateTime close = day.atTime(line.endHour(), 0);
            LocalDateTime begin = from.isAfter(open) ? from : open;
            LocalDateTime end = to.isBefore(close) ? to : close;
            if (end.isAfter(begin)) {
                total += Duration.between(begin, end).toMinutes();
            }
        }
        return total;
    }
}
