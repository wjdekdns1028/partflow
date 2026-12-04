package com.daun.simulator.kpi;

import java.time.LocalDateTime;

/**
 * 어느 가상 시각까지의 누적 KPI(요구사항 10.2). 금액은 원 단위다.
 *
 * @param lineStopHours    가동 시간(06–22시) 중 라인이 멈춰 있던 시간
 * @param lostVehicles     참고 수치: 정지 시간 × 시간당 생산 능력
 * @param lostContribution 참고 수치: 못 만든 대수 × 평균 공헌이익. 이익 기여에서 빼지 않는다
 * @param onTimeRate       납기가 지난 계획이 없으면 null
 * @param profit           이익 기여 = 공헌이익 − (고정비 손실 + 재고 유지비 + 긴급 비용 + 리콜 비용)
 */
@com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
public record KpiPoint(LocalDateTime simTime, int producedStd, int producedPrm, long revenue, long contribution,
        double lineStopHours, double lostVehicles, long lostContribution, int plansDue, int plansOnTime,
        Double onTimeRate, long avgInventoryValue, int urgentOrders, int recallVehicles, int recallIssues,
        long fixedLoss, long holdingCost, long urgentCost, long recallCost, long profit) {

    @com.fasterxml.jackson.annotation.JsonIgnore
    public int produced() {
        return producedStd + producedPrm;
    }
}
