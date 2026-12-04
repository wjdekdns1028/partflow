package com.daun.simulator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.daun.simulator.agent.BaselineBuyerAgent;
import com.daun.simulator.agent.DealerAgent;
import com.daun.simulator.agent.EventAgent;
import com.daun.simulator.compare.SimRun;
import com.daun.simulator.compare.SimRun.Case;
import com.daun.simulator.kpi.KpiPoint;

/**
 * 요구사항 10.1 (FR-KPI-01, 02): BASELINE 모드로 가상 7일을 에러 없이 완주하고, 같은 시드의 PARTFLOW 실행과
 * 외부 조건(딜러 주문, 공급 중단, 물류 지연, 숨은 불량)이 같다. 발주하는 방법만 다르다.
 */
class BaselineRunTest {

    static PartflowServer baselineServer;
    static SimRun baseline;
    static SimRun partflow;

    @BeforeAll
    static void run() {
        baselineServer = PartflowServer.start(false, false);
        baseline = SimRun.run(baselineServer.baseUrl(), Case.BASELINE_11, 42, 7, null, null, false);
        partflow = SimRun.run(PartflowServer.shared().baseUrl(), Case.PARTFLOW, 42, 7, null, null, false);
    }

    @AfterAll
    static void close() {
        baselineServer.close();
    }

    @Test
    void BASELINE_모드로_가상_7일을_완주하고_에러가_0건이다() {
        KpiPoint kpi = baseline.report().finalKpi();
        SimE2eTest.report("baseline-run", """
                시드 42, MAX 배속, 가상 7일 (실제 BASELINE %.1f초, PARTFLOW %.1f초)
                BASELINE 1.1: 생산 %d대, 정지 %.2fh, 평균 재고 %,d원, 긴급 발주 %d회, 리콜 대상 %d대, 이익 기여 %,d원, 에러 %d
                PARTFLOW    : 생산 %d대, 정지 %.2fh, 평균 재고 %,d원, 긴급 발주 %d회, 리콜 대상 %d대, 이익 기여 %,d원, 에러 %d
                정기 발주 %d건, 긴급 발주(담당자) %d건
                """.formatted(baseline.realSeconds(), partflow.realSeconds(), kpi.produced(), kpi.lineStopHours(),
                kpi.avgInventoryValue(), kpi.urgentOrders(), kpi.recallVehicles(), kpi.profit(), baseline.errors(),
                partflow.report().finalKpi().produced(), partflow.report().finalKpi().lineStopHours(),
                partflow.report().finalKpi().avgInventoryValue(), partflow.report().finalKpi().urgentOrders(),
                partflow.report().finalKpi().recallVehicles(), partflow.report().finalKpi().profit(),
                partflow.errors(), baseline.marksOf(BaselineBuyerAgent.MARK_ORDER).size(),
                baseline.marksOf(BaselineBuyerAgent.MARK_URGENT).size()));

        assertThat(baseline.errors()).isZero();
        assertThat(baseline.stoppedReason()).contains("stop-at", "2026-12-08T06:00");
        assertThat(baseline.report().label()).isEqualTo("BASELINE");
        assertThat(baseline.report().series()).hasSize(7 * 24);
        assertThat(kpi.produced()).isPositive();
        // 첫날과 월요일(12-07)에 정기 발주를 냈다
        assertThat(baseline.timesOf(BaselineBuyerAgent.MARK_ORDER)).contains("2026-12-01T06:00", "2026-12-07T06:00");
        assertThat(partflow.errors()).isZero();
        assertThat(partflow.marksOf(BaselineBuyerAgent.MARK_ORDER)).isEmpty();
    }

    @Test
    void 같은_시드면_두_방식의_딜러_주문과_사건이_같다() {
        assertThat(baseline.marksOf(DealerAgent.MARK_ORDER)).isNotEmpty()
                .isEqualTo(partflow.marksOf(DealerAgent.MARK_ORDER));
        assertThat(baseline.marksOf(EventAgent.SUPPLIER_HALT)).isEqualTo(partflow.marksOf(EventAgent.SUPPLIER_HALT));
        assertThat(baseline.timesOf(EventAgent.LOGISTICS_DELAY))
                .isEqualTo(partflow.timesOf(EventAgent.LOGISTICS_DELAY));
        assertThat(baseline.marksOf(EventAgent.HIDDEN_DEFECT)).isEqualTo(partflow.marksOf(EventAgent.HIDDEN_DEFECT));
    }
}
