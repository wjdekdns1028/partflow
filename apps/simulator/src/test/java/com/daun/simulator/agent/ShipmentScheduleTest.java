package com.daun.simulator.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDateTime;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import com.daun.simulator.config.SimProperties;
import com.daun.simulator.support.TestProps;

/** FR-SIM-11: 출하 시각 = ACK + 준비 시간(+ 지연). FR-SIM-12: 수량마다 불합격률. */
class ShipmentScheduleTest {

    private static final LocalDateTime ACK = LocalDateTime.parse("2026-12-01T07:00:00");
    private static final SimProperties.Supplier SUP04 = TestProps.defaults().suppliers().get("SUP-04");

    @Test
    void 출하_시각은_ACK에_준비_시간을_더한_시각이다() {
        assertThat(ShipmentSchedule.shipAt(ACK, 9, 0)).isEqualTo(LocalDateTime.parse("2026-12-01T16:00:00"));
    }

    @Test
    void 지연에_걸리면_지연_시간만큼_더_늦다() {
        assertThat(ShipmentSchedule.shipAt(ACK, 9, 16)).isEqualTo(LocalDateTime.parse("2026-12-02T08:00:00"));
    }

    @Test
    void 보충_납품은_준비_시간의_절반_뒤에_나간다() {
        assertThat(ShipmentSchedule.refillAt(ACK, 6)).isEqualTo(LocalDateTime.parse("2026-12-01T10:00:00"));
        // 준비 9시간의 절반은 4시간 30분
        assertThat(ShipmentSchedule.refillAt(ACK, 9)).isEqualTo(LocalDateTime.parse("2026-12-01T11:30:00"));
    }

    @Test
    void 공급_중단_중이면_중단이_끝나는_시각으로_미룬다() {
        LocalDateTime shipAt = LocalDateTime.parse("2026-12-01T16:00:00");
        LocalDateTime haltedUntil = LocalDateTime.parse("2026-12-02T12:00:00");

        assertThat(ShipmentSchedule.afterHalt(shipAt, haltedUntil)).isEqualTo(haltedUntil);
    }

    @Test
    void 중단이_없거나_이미_끝났으면_그대로_출하한다() {
        LocalDateTime shipAt = LocalDateTime.parse("2026-12-01T16:00:00");

        assertThat(ShipmentSchedule.afterHalt(shipAt, null)).isEqualTo(shipAt);
        assertThat(ShipmentSchedule.afterHalt(shipAt, LocalDateTime.parse("2026-12-01T12:00:00"))).isEqualTo(shipAt);
        // 중단이 끝나는 바로 그 시각에는 출하할 수 있다
        assertThat(ShipmentSchedule.afterHalt(shipAt, shipAt)).isEqualTo(shipAt);
    }

    @Test
    void 지연_시간은_0이거나_협력사의_지연_범위_안이고_확률은_설정과_비슷하다() {
        Random random = new Random(7);
        Set<Integer> seen = new TreeSet<>();
        int delayed = 0;
        int trials = 20_000;
        for (int i = 0; i < trials; i++) {
            int hours = ShipmentSchedule.delayHours(random, SUP04);
            seen.add(hours);
            if (hours > 0) {
                delayed++;
            }
        }

        // 동아전장: 지연 확률 40%, 8~16시간
        assertThat(seen).containsExactly(0, 8, 9, 10, 11, 12, 13, 14, 15, 16);
        assertThat(delayed / (double) trials).isCloseTo(0.40, within(0.02));
    }

    @Test
    void 지연_확률이_0이면_지연하지_않고_1이면_항상_지연한다() {
        Random random = new Random(1);
        SimProperties.Supplier never = new SimProperties.Supplier("x", 1, 0.0, 6, 12, 0, 1);
        SimProperties.Supplier always = new SimProperties.Supplier("x", 1, 1.0, 6, 6, 0, 1);

        for (int i = 0; i < 100; i++) {
            assertThat(ShipmentSchedule.delayHours(random, never)).isZero();
            assertThat(ShipmentSchedule.delayHours(random, always)).isEqualTo(6);
        }
    }

    @Test
    void 불합격_수량은_0_이상_납품_수량_이하이고_비율은_불합격률과_비슷하다() {
        Random random = new Random(3);
        long failed = 0;
        int rounds = 200;
        for (int i = 0; i < rounds; i++) {
            int fail = ShipmentSchedule.failQty(random, 1000, 0.03);
            assertThat(fail).isBetween(0, 1000);
            failed += fail;
        }

        assertThat(failed / (rounds * 1000.0)).isCloseTo(0.03, within(0.003));
    }

    @Test
    void 불합격률이_0이면_전부_합격이고_1이면_전부_불합격이다() {
        Random random = new Random(3);

        assertThat(ShipmentSchedule.failQty(random, 500, 0.0)).isZero();
        assertThat(ShipmentSchedule.failQty(random, 500, 1.0)).isEqualTo(500);
        assertThat(ShipmentSchedule.failQty(random, 0, 0.5)).isZero();
    }
}
