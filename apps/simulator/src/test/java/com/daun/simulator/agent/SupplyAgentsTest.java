package com.daun.simulator.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;
import com.daun.simulator.support.ScriptedPartflow;
import com.daun.simulator.support.TestProps;

/** 딜러·협력사·물류·생산 라인의 일정(FR-SIM-10~13). 부품다있소는 대본대로 답하는 가짜다. */
class SupplyAgentsTest {

    private final ScriptedPartflow api = new ScriptedPartflow();
    private SimWorld world;

    private SimEngine engine(SimProperties properties) {
        world = new SimWorld(properties, TestProps.measure());
        SimEngine engine = new SimEngine(properties, api, world, List.of(new DealerAgent(properties),
                new SupplierAgent(world), new LineAgent(properties, world, new ServiceShopAgent(properties, world))));
        engine.reset();
        return engine;
    }

    private static void steps(SimEngine engine, int count) {
        for (int i = 0; i < count; i++) {
            assertThat(engine.step()).isTrue();
        }
    }

    private List<String> calls(String prefix) {
        return api.calls.stream().filter(call -> call.startsWith(prefix)).toList();
    }

    private static int qtyOf(String planCall) {
        return Integer.parseInt(planCall.split(" ")[3]);
    }

    @Test
    void 딜러는_초기화_직후_첫_주문을_넣는다_납기는_다음_날_22시() {
        engine(TestProps.calm("MAX"));

        List<String> plans = calls("plan ");
        assertThat(plans).hasSize(2);
        assertThat(plans.get(0)).startsWith("plan 2026-12-01T06:00 DA1-STD ").endsWith("due=2026-12-02T22:00");
        assertThat(plans.get(1)).startsWith("plan 2026-12-01T06:00 DA1-PRM ").endsWith("due=2026-12-02T22:00");
        assertThat(qtyOf(plans.get(0))).isBetween(9, 12);
        assertThat(qtyOf(plans.get(1))).isBetween(3, 5);
    }

    @Test
    void 딜러는_매일_0시에_주문을_넣는다_납기는_다다음_날_22시이고_0시_시계보다_먼저다() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        api.calls.clear();

        steps(engine, 18 + 24);     // 12-03 00:00까지

        List<String> plans = calls("plan ");
        assertThat(plans).hasSize(4);
        assertThat(plans.get(0)).startsWith("plan 2026-12-02T00:00 DA1-STD ").endsWith("due=2026-12-04T22:00");
        assertThat(plans.get(1)).startsWith("plan 2026-12-02T00:00 DA1-PRM ").endsWith("due=2026-12-04T22:00");
        assertThat(plans.get(2)).startsWith("plan 2026-12-03T00:00 DA1-STD ").endsWith("due=2026-12-05T22:00");
        for (int i = 0; i < 4; i += 2) {
            assertThat(qtyOf(plans.get(i))).isBetween(9, 12);
            assertThat(qtyOf(plans.get(i + 1))).isBetween(3, 5);
        }
        // 00시의 주문이 00시 MRP(시계 호출)보다 앞선다(FR-SIM-01)
        assertThat(api.calls.indexOf(plans.get(1)))
                .isLessThan(api.calls.indexOf("clock 2026-12-02T00:00 speed=20"));
        assertThat(engine.stats().get(SimStats.PLANS)).isEqualTo(6);
    }

    @Test
    void 협력사는_정각에_ACK하고_준비_시간_뒤_출하하고_운송_시간_뒤_입고된다() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        api.addOrder("SUP-06", "PO-1", 3000);       // 우진볼트: 준비 2시간, 운송 2시간

        steps(engine, 5);

        assertThat(calls("ack ")).containsExactly("ack 2026-12-01T06:00 PO-1");
        assertThat(calls("ship ")).containsExactly(
                "ship 2026-12-01T08:00 DLV-SUP-06-0001 PO-1 qty=3000 eta=2026-12-01T10:00");
        assertThat(calls("receive ")).containsExactly("receive 2026-12-01T10:00 DLV-SUP-06-0001 pass=3000 fail=0");
        assertThat(api.statusOf("PO-1")).isEqualTo("RECEIVED");
        assertThat(world.inTransit()).isEmpty();
        assertThat(world.supplier("SUP-06").lastLotNo()).isEqualTo("LOT-1");
        assertThat(engine.stats().get(SimStats.RECEIPTS)).isEqualTo(1);
        assertThat(engine.stats().get(SimStats.ERRORS)).isZero();
    }

    @Test
    void 나중에_온_발주는_그다음_정각에_ACK한다() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        steps(engine, 3);                            // 09:00
        api.addOrder("SUP-04", "PO-9", 64);          // 동아전장: 준비 9시간, 운송 5시간

        steps(engine, 16);

        assertThat(calls("ack ")).containsExactly("ack 2026-12-01T10:00 PO-9");
        assertThat(calls("ship ")).containsExactly(
                "ship 2026-12-01T19:00 DLV-SUP-04-0001 PO-9 qty=64 eta=2026-12-02T00:00");
        assertThat(calls("receive ")).containsExactly("receive 2026-12-02T00:00 DLV-SUP-04-0001 pass=64 fail=0");
    }

    @Test
    void 지연에_걸리면_지연_시간만큼_늦게_출하한다() {
        // 항상 지연, 지연 시간은 정확히 7시간
        SimProperties properties = TestProps.withSupplier(TestProps.calm("MAX"), "SUP-06",
                new SimProperties.Supplier("우진볼트", 2, 1.0, 7, 7, 0.0, 2));
        SimEngine engine = engine(properties);
        api.addOrder("SUP-06", "PO-1", 100);

        steps(engine, 12);

        assertThat(calls("ship ")).containsExactly(
                "ship 2026-12-01T15:00 DLV-SUP-06-0001 PO-1 qty=100 eta=2026-12-01T17:00");
    }

    @Test
    void 공급_중단_중이면_중단이_끝날_때까지_출하를_미룬다() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        api.addOrder("SUP-06", "PO-1", 100);
        world.supplier("SUP-06").haltUntil(LocalDateTime.parse("2026-12-02T07:00:00"));

        steps(engine, 20);
        assertThat(calls("ack ")).hasSize(1);        // ACK는 한다
        assertThat(calls("ship ")).isEmpty();

        steps(engine, 10);
        assertThat(calls("ship ")).containsExactly(
                "ship 2026-12-02T07:00 DLV-SUP-06-0001 PO-1 qty=100 eta=2026-12-02T09:00");
    }

    @Test
    void 불합격분은_준비_시간의_절반_뒤에_한_번만_보충_납품한다() {
        // 대한시트: 준비 6시간, 운송 4시간. 불합격률 100%라 전량이 불합격으로 돌아온다
        SimProperties properties = TestProps.withSupplier(TestProps.calm("MAX"), "SUP-01",
                new SimProperties.Supplier("대한시트", 6, 0.0, 6, 12, 1.0, 4));
        SimEngine engine = engine(properties);
        api.addOrder("SUP-01", "PO-1", 30);

        steps(engine, 16);      // 22:00

        assertThat(calls("ship ")).containsExactly(
                "ship 2026-12-01T12:00 DLV-SUP-01-0001 PO-1 qty=30 eta=2026-12-01T16:00",
                // 16:00 입고에서 전량 불합격 → 16:00 조회에서 PARTIAL 발견 → 3시간 뒤 보충
                "ship 2026-12-01T19:00 DLV-SUP-01-0002 PO-1 qty=30 eta=2026-12-01T23:00");
        assertThat(calls("receive ")).containsExactly("receive 2026-12-01T16:00 DLV-SUP-01-0001 pass=0 fail=30");
        assertThat(calls("ack ")).hasSize(1);
    }

    @Test
    void 물류_지연으로_eta가_늦춰지면_새_eta에_입고한다() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        api.addOrder("SUP-06", "PO-1", 100);
        steps(engine, 3);       // 09:00, 운송 중(eta 10:00)
        world.inTransit().get("DLV-SUP-06-0001").eta(LocalDateTime.parse("2026-12-01T16:00:00"));

        steps(engine, 4);
        assertThat(calls("receive ")).isEmpty();

        steps(engine, 4);
        assertThat(calls("receive ")).containsExactly("receive 2026-12-01T16:00 DLV-SUP-06-0001 pass=100 fail=0");
    }

    @Test
    void 라인은_06시부터_21시까지_택트마다_생산을_시도한다_하루_16번() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        api.produceFallback = "OK";

        steps(engine, 48);      // 12-03 06:00

        List<String> produced = calls("produce ");
        assertThat(produced.get(0)).isEqualTo("produce 2026-12-01T06:00 OK");
        assertThat(produced.get(15)).isEqualTo("produce 2026-12-01T21:00 OK");
        assertThat(produced.get(16)).isEqualTo("produce 2026-12-02T06:00 OK");
        assertThat(produced).hasSize(33);            // 16 + 16 + 12-03 06:00
        assertThat(engine.stats().get(SimStats.PRODUCED)).isEqualTo(33);
        assertThat(engine.stats().get(SimStats.LINE_STOPS)).isZero();
    }

    @Test
    void 재고가_부족하면_15분_뒤_다시_시도하고_정지와_재개를_한_번씩_센다() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        api.produceScript.addAll(List.of("OK", "INSUFFICIENT_STOCK", "INSUFFICIENT_STOCK", "INSUFFICIENT_STOCK",
                "OK", "NO_OPEN_PLAN", "OK"));

        steps(engine, 5);

        assertThat(calls("produce ")).containsExactly(
                "produce 2026-12-01T06:00 OK",
                "produce 2026-12-01T07:00 INSUFFICIENT_STOCK",
                "produce 2026-12-01T07:15 INSUFFICIENT_STOCK",
                "produce 2026-12-01T07:30 INSUFFICIENT_STOCK",
                "produce 2026-12-01T07:45 OK",
                "produce 2026-12-01T08:45 NO_OPEN_PLAN",     // 계획이 없으면 다음 택트까지 쉰다
                "produce 2026-12-01T09:45 OK",
                "produce 2026-12-01T10:45 NO_OPEN_PLAN");
        assertThat(engine.stats().get(SimStats.PRODUCED)).isEqualTo(3);
        assertThat(engine.stats().get(SimStats.LINE_STOPS)).isEqualTo(1);
        assertThat(engine.stats().get(SimStats.LINE_RESUMES)).isEqualTo(1);
        assertThat(engine.stats().get(SimStats.ERRORS)).isZero();     // 예상한 409는 에러가 아니다
        assertThat(world.firstMark(LineAgent.MARK_STOPPED).at()).isEqualTo("2026-12-01T07:00:00");
        assertThat(world.firstMark(LineAgent.MARK_RESUMED).at()).isEqualTo("2026-12-01T07:45:00");
    }

    @Test
    void 같은_시드면_같은_흐름이고_시드가_다르면_다르다() {
        assertThat(run(42)).isEqualTo(run(42));
        assertThat(run(42)).isNotEqualTo(run(7));
    }

    private List<String> run(long seed) {
        ScriptedPartflow fake = new ScriptedPartflow();
        fake.produceFallback = "OK";
        SimProperties d = TestProps.with("MAX", null);
        SimProperties properties = new SimProperties(seed, d.speed(), d.startTime(), d.stopAt(), d.resetOnStart(),
                d.loopEnabled(), d.allowedOrigins(), d.partflow(), d.retry(), d.dealer(), d.line(), d.claim(),
                d.quality(), d.events(), d.suppliers());
        SimWorld w = new SimWorld(properties, TestProps.measure());
        SimEngine engine = new SimEngine(properties, fake, w, List.of(new DealerAgent(properties),
                new SupplierAgent(w), new LineAgent(properties, w, new ServiceShopAgent(properties, w))));
        engine.reset();
        for (int i = 0; i < 20; i++) {
            fake.addOrder("SUP-0" + (i % 6 + 1), "PO-" + i, 500);
        }
        for (int i = 0; i < 96; i++) {
            engine.step();
        }
        return List.copyOf(fake.calls);
    }

    @Test
    void 부품다있소가_잠깐_죽어도_살아난_뒤_납품이_빠지지_않고_이어진다() {
        SimEngine engine = engine(TestProps.calm("MAX"));
        api.addOrder("SUP-06", "PO-1", 100);
        steps(engine, 1);                            // 07:00, ACK 완료

        api.down = true;
        assertThat(engine.step()).isFalse();         // 08:00 출하 작업이 실패한다
        assertThat(engine.speed().paused()).isTrue();

        api.down = false;
        engine.changeSpeed(com.daun.simulator.engine.Speed.MAX);
        steps(engine, 4);

        assertThat(calls("ship ")).containsExactly(
                "ship 2026-12-01T08:00 DLV-SUP-06-0001 PO-1 qty=100 eta=2026-12-01T10:00");
        assertThat(calls("receive ")).hasSize(1);
        assertThat(api.statusOf("PO-1")).isEqualTo("RECEIVED");
    }
}
