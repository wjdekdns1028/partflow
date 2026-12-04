package com.daun.simulator.kpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.daun.simulator.support.TestProps;

/** 요구사항 10.2·10.3: KPI 계산. 금액은 원 단위다. */
class KpiLedgerTest {

    static final LocalDateTime START = LocalDateTime.parse("2026-12-01T06:00:00");
    static final long MAN = 10_000L;

    KpiLedger ledger;

    @BeforeEach
    void setUp() {
        ledger = new KpiLedger(TestProps.measure().economics(), TestProps.defaults().line(), "DA1-STD", "DA1-PRM",
                START);
    }

    static LocalDateTime at(String text) {
        return LocalDateTime.parse(text);
    }

    @Test
    void 매출과_공헌이익은_사양별_값을_더한다() {
        ledger.produced(at("2026-12-01T06:00:00"), "DA1-STD", "P1");
        ledger.produced(at("2026-12-01T07:00:00"), "DA1-STD", "P1");
        ledger.produced(at("2026-12-01T08:00:00"), "DA1-PRM", "P2");

        KpiPoint point = ledger.current(at("2026-12-01T09:00:00"));

        assertThat(point.producedStd()).isEqualTo(2);
        assertThat(point.producedPrm()).isEqualTo(1);
        assertThat(point.revenue()).isEqualTo((3200 * 2 + 3900) * MAN);
        assertThat(point.contribution()).isEqualTo((450 * 2 + 600) * MAN);
    }

    @Test
    void 라인_정지_시간은_정지부터_재개까지다() {
        ledger.lineStopped(at("2026-12-01T10:00:00"));
        ledger.lineResumed(at("2026-12-01T12:30:00"));

        KpiPoint point = ledger.current(at("2026-12-01T15:00:00"));

        assertThat(point.lineStopHours()).isEqualTo(2.5);
        assertThat(point.fixedLoss()).isEqualTo(750 * MAN);
    }

    @Test
    void 가동_시간_밖의_정지는_세지_않는다() {
        // 20:00에 멈춰 다음 날 08:00에 재개: 20~22시 2시간 + 06~08시 2시간
        ledger.lineStopped(at("2026-12-01T20:00:00"));
        ledger.lineResumed(at("2026-12-02T08:00:00"));

        assertThat(ledger.current(at("2026-12-02T09:00:00")).lineStopHours()).isEqualTo(4.0);
    }

    @Test
    void 아직_멈춰_있으면_지금까지를_센다() {
        ledger.lineStopped(at("2026-12-01T10:00:00"));

        assertThat(ledger.current(at("2026-12-01T13:00:00")).lineStopHours()).isEqualTo(3.0);
        assertThat(ledger.current(at("2026-12-01T14:15:00")).lineStopHours()).isEqualTo(4.25);
    }

    @Test
    void 정지가_두_번_겹쳐_와도_한_번으로_센다() {
        ledger.lineStopped(at("2026-12-01T10:00:00"));
        ledger.lineStopped(at("2026-12-01T11:00:00"));
        ledger.lineResumed(at("2026-12-01T12:00:00"));
        ledger.lineResumed(at("2026-12-01T13:00:00"));

        assertThat(ledger.current(at("2026-12-01T14:00:00")).lineStopHours()).isEqualTo(2.0);
    }

    @Test
    void 못_만든_대수는_정지_시간에_시간당_생산_능력을_곱한_참고_수치다() {
        ledger.lineStopped(at("2026-12-01T10:00:00"));
        ledger.lineResumed(at("2026-12-01T14:00:00"));

        KpiPoint point = ledger.current(at("2026-12-01T15:00:00"));

        // 택트 60분 → 시간당 1대. 공헌이익은 STD:PRM = 3:1 가중 평균(487.5만 원)
        assertThat(point.lostVehicles()).isEqualTo(4.0);
        assertThat(point.lostContribution()).isEqualTo(4 * 4_875_000L);
    }

    @Test
    void 평균_재고_금액은_정각_표본의_평균이고_유지비는_연_20퍼센트를_날수로_나눈다() {
        ledger.sample(at("2026-12-02T06:00:00"), 100_000_000L);
        ledger.sample(at("2026-12-03T06:00:00"), 300_000_000L);

        KpiPoint point = ledger.current(at("2026-12-03T06:00:00"));

        assertThat(point.avgInventoryValue()).isEqualTo(200_000_000L);
        // 2억 × 20% × 2일 / 365
        assertThat((double) point.holdingCost()).isCloseTo(200_000_000L * 0.2 * 2 / 365, within(1.0));
    }

    @Test
    void 이익_기여는_공헌이익에서_고정비_손실과_재고_유지비와_긴급_비용과_리콜_비용을_뺀다() {
        ledger.produced(at("2026-12-01T06:00:00"), "DA1-STD", "P1");
        ledger.produced(at("2026-12-01T07:00:00"), "DA1-PRM", "P2");
        ledger.lineStopped(at("2026-12-01T10:00:00"));
        ledger.lineResumed(at("2026-12-01T12:00:00"));
        ledger.urgentOrder();
        ledger.urgentOrder();
        ledger.recall(3, 1);
        ledger.sample(at("2026-12-02T06:00:00"), 365_000_000L);

        KpiPoint point = ledger.current(at("2026-12-02T06:00:00"));

        long contribution = (450 + 600) * MAN;
        long fixedLoss = 2 * 300 * MAN;
        long holding = 200_000L;                 // 3.65억 × 20% × 1일 / 365
        long urgent = 2 * 80 * MAN;
        long recall = 3 * 120 * MAN;
        assertThat(point.urgentOrders()).isEqualTo(2);
        assertThat(point.recallVehicles()).isEqualTo(3);
        assertThat(point.recallIssues()).isEqualTo(1);
        assertThat(point.holdingCost()).isEqualTo(holding);
        assertThat(point.profit()).isEqualTo(contribution - fixedLoss - holding - urgent - recall);
        // 못 만든 차의 공헌이익은 참고 수치일 뿐, 이익 기여에서 또 빼지 않는다
        assertThat(point.lostContribution()).isPositive();
    }

    @Test
    void 납기_준수율은_납기가_지난_계획_중_마지막_차가_납기_안에_나온_비율이다() {
        ledger.planCreated("ON-TIME", 2, at("2026-12-02T22:00:00"));
        ledger.planCreated("LATE", 1, at("2026-12-02T22:00:00"));
        ledger.planCreated("NOT-DONE", 1, at("2026-12-02T22:00:00"));
        ledger.planCreated("FUTURE", 1, at("2026-12-05T22:00:00"));
        ledger.produced(at("2026-12-01T08:00:00"), "DA1-STD", "ON-TIME");
        ledger.produced(at("2026-12-02T22:00:00"), "DA1-STD", "ON-TIME");
        ledger.produced(at("2026-12-02T22:15:00"), "DA1-STD", "LATE");

        KpiPoint point = ledger.current(at("2026-12-03T06:00:00"));

        assertThat(point.plansDue()).isEqualTo(3);
        assertThat(point.plansOnTime()).isEqualTo(1);
        assertThat(point.onTimeRate()).isCloseTo(1.0 / 3, within(1e-9));
    }

    @Test
    void 납기가_지난_계획이_없으면_준수율은_비어_있다() {
        ledger.planCreated("FUTURE", 1, at("2026-12-05T22:00:00"));

        assertThat(ledger.current(at("2026-12-02T06:00:00")).onTimeRate()).isNull();
    }

    @Test
    void 표본을_넣을_때마다_시계열에_한_점이_쌓인다() {
        ledger.sample(at("2026-12-01T07:00:00"), 10L);
        ledger.produced(at("2026-12-01T07:30:00"), "DA1-STD", "P1");
        ledger.sample(at("2026-12-01T08:00:00"), 30L);

        assertThat(ledger.series()).extracting(KpiPoint::simTime)
                .containsExactly(at("2026-12-01T07:00:00"), at("2026-12-01T08:00:00"));
        assertThat(ledger.series().get(0).revenue()).isZero();
        assertThat(ledger.series().get(1).revenue()).isEqualTo(3200 * MAN);
        assertThat(ledger.series().get(1).avgInventoryValue()).isEqualTo(20L);
    }
}
