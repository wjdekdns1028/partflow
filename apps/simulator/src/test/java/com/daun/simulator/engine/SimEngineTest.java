package com.daun.simulator.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.daun.simulator.config.SimProperties;
import com.daun.simulator.support.FakePartflowApi;
import com.daun.simulator.support.TestProps;

/** FR-SIM-01~03, 05, 06과 5.6: 스텝의 실행 순서, 배속, 멈춤. */
class SimEngineTest {

    private static final LocalDateTime START = TestProps.START;

    private final FakePartflowApi api = new FakePartflowApi();
    private final List<String> log = api.calls;

    private SimEngine engine(SimProperties properties, Agent... agents) {
        return new SimEngine(properties, api, new SimWorld(properties, TestProps.measure()), List.of(agents));
    }

    private Task named(String name) {
        return at -> log.add(name + " " + at);
    }

    @Test
    void 초기화는_부품다있소를_초기화하고_시계를_맞춘_뒤_에이전트를_시작한다() {
        SimEngine engine = engine(TestProps.with("5", null), context -> log.add("agent start " + context.now()));

        engine.reset();

        assertThat(log).containsExactly("reset", "clock 2026-12-01T06:00 speed=5", "agent start 2026-12-01T06:00");
        assertThat(engine.initialized()).isTrue();
        assertThat(engine.now()).isEqualTo(START);
        assertThat(engine.speed().label()).isEqualTo("5");
    }

    @Test
    void 한_스텝은_그_정각까지의_작업을_시각_순서로_실행한_뒤_시계를_보낸다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        log.clear();
        engine.schedule(START.plusMinutes(30), "b", named("b"));
        engine.schedule(START.plusHours(1), "c", named("c"));          // 정각 작업도 이번 스텝이다
        engine.schedule(START.plusMinutes(10), "a", named("a"));
        engine.schedule(START.plusMinutes(61), "d", named("d"));       // 다음 스텝

        assertThat(engine.step()).isTrue();

        assertThat(log).containsExactly("a 2026-12-01T06:10", "b 2026-12-01T06:30", "c 2026-12-01T07:00",
                "clock 2026-12-01T07:00 speed=1");
        assertThat(engine.now()).isEqualTo(START.plusHours(1));
        assertThat(engine.pendingTasks()).isEqualTo(1);

        log.clear();
        engine.step();
        assertThat(log).containsExactly("d 2026-12-01T07:01", "clock 2026-12-01T08:00 speed=1");
    }

    @Test
    void 시각이_같은_작업은_예약한_순서대로_실행한다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        log.clear();
        for (String name : List.of("first", "second", "third", "fourth")) {
            engine.schedule(START.plusHours(1), name, at -> log.add(name));
        }

        engine.step();

        assertThat(log).containsExactly("first", "second", "third", "fourth", "clock 2026-12-01T07:00 speed=1");
    }

    @Test
    void 실행_중에_같은_시간대로_예약한_작업은_같은_스텝에서_실행한다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        log.clear();
        // 라인의 15분 뒤 재시도: 06:00 → 06:15 → 06:30
        engine.schedule(START, "try", at -> {
            log.add("try " + at);
            engine.schedule(at.plusMinutes(15), "retry", at2 -> {
                log.add("retry " + at2);
                engine.schedule(at2.plusHours(1), "next", named("next"));
            });
        });

        engine.step();

        assertThat(log).containsExactly("try 2026-12-01T06:00", "retry 2026-12-01T06:15",
                "clock 2026-12-01T07:00 speed=1");
        assertThat(engine.pendingTasks()).isEqualTo(1);
    }

    @Test
    void 지난_시각으로_예약한_작업은_지금_실행_중인_작업의_시각으로_당겨진다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        log.clear();
        engine.schedule(START.plusMinutes(40), "late", at ->
                engine.schedule(START.plusMinutes(5), "past", named("past")));

        engine.step();

        // X-Sim-Time이 뒤로 가지 않는다
        assertThat(log).containsExactly("past 2026-12-01T06:40", "clock 2026-12-01T07:00 speed=1");
    }

    @Test
    void 부품다있소가_응답하지_않으면_시계를_멈추고_실패한_작업을_큐에_남긴다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        log.clear();
        List<String> ran = new ArrayList<>();
        engine.schedule(START.plusMinutes(10), "ok", at -> ran.add("ok"));
        engine.schedule(START.plusMinutes(20), "call", at -> {
            engine.api().produce(at);
            ran.add("call");
        });
        engine.schedule(START.plusMinutes(30), "after", at -> ran.add("after"));

        api.down = true;
        assertThat(engine.step()).isFalse();

        assertThat(ran).containsExactly("ok");
        assertThat(engine.speed().paused()).isTrue();
        assertThat(engine.stoppedReason()).isNotNull();
        assertThat(engine.now()).isEqualTo(START);                      // 시계는 나아가지 않았다
        assertThat(engine.pendingTasks()).isEqualTo(2);                 // 실패한 작업과 그 뒤 작업
        assertThat(engine.stats().get(SimStats.ERRORS)).isEqualTo(1);

        // 살아난 뒤 배속을 올리면 실패한 작업부터 실행한다
        api.down = false;
        engine.changeSpeed(Speed.parse("1"));
        assertThat(engine.stoppedReason()).isNull();
        assertThat(engine.step()).isTrue();
        assertThat(ran).containsExactly("ok", "call", "after");
        assertThat(engine.now()).isEqualTo(START.plusHours(1));
    }

    @Test
    void 시계_호출이_실패해도_다음_스텝에서_같은_정각을_다시_보낸다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        log.clear();
        engine.schedule(START.plusMinutes(10), "once", at -> {
            log.add("once");
            api.down = true;        // 작업은 끝났고, 그 뒤 시계 호출이 실패한다
        });

        assertThat(engine.step()).isFalse();
        assertThat(engine.now()).isEqualTo(START);

        api.down = false;
        engine.changeSpeed(Speed.parse("1"));
        log.clear();
        engine.step();
        assertThat(log).containsExactly("clock 2026-12-01T07:00 speed=1");   // 작업은 다시 실행하지 않는다
    }

    @Test
    void 배속을_바꾸면_즉시_시계를_한_번_더_보낸다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        log.clear();

        engine.changeSpeed(Speed.parse("20"));
        engine.changeSpeed(Speed.PAUSED);

        assertThat(log).containsExactly("clock 2026-12-01T06:00 speed=20", "clock 2026-12-01T06:00 speed=0");
        assertThat(engine.speed().paused()).isTrue();
    }

    @Test
    void 정지_상태에서는_스텝을_실행하지_않는다() {
        SimEngine engine = engine(TestProps.with("0", null));
        engine.reset();
        log.clear();

        assertThat(engine.step()).isFalse();

        assertThat(log).isEmpty();
        assertThat(engine.now()).isEqualTo(START);
    }

    @Test
    void stopAt의_스텝까지_실행하고_배속을_0으로_바꾼다() {
        SimEngine engine = engine(TestProps.with("MAX", START.plusHours(3)));
        engine.reset();
        log.clear();

        int steps = 0;
        while (engine.step()) {
            steps++;
        }

        assertThat(steps).isEqualTo(3);
        assertThat(engine.now()).isEqualTo(START.plusHours(3));
        assertThat(engine.speed().paused()).isTrue();
        assertThat(log).containsExactly("clock 2026-12-01T07:00 speed=20", "clock 2026-12-01T08:00 speed=20",
                "clock 2026-12-01T09:00 speed=20", "clock 2026-12-01T09:00 speed=0");
    }

    @Test
    void 초기화에_실패하면_정지_상태로_남고_다시_초기화할_수_있다() {
        SimEngine engine = engine(TestProps.defaults());
        api.down = true;

        engine.reset();

        assertThat(engine.initialized()).isFalse();
        assertThat(engine.speed().paused()).isTrue();
        assertThat(engine.stoppedReason()).isNotNull();
        assertThat(engine.step()).isFalse();

        api.down = false;
        engine.reset();
        assertThat(engine.initialized()).isTrue();
        assertThat(engine.speed().label()).isEqualTo("1");
    }

    @Test
    void 초기화하면_큐와_누적_수치를_비운다() {
        SimEngine engine = engine(TestProps.defaults());
        engine.reset();
        engine.schedule(START.plusHours(5), "x", named("x"));
        engine.step();
        engine.stats().inc(SimStats.PRODUCED);

        engine.reset();

        assertThat(engine.pendingTasks()).isZero();
        assertThat(engine.now()).isEqualTo(START);
        assertThat(engine.stats().get(SimStats.PRODUCED)).isZero();
        assertThat(engine.stats().get(SimStats.STEPS)).isZero();
    }
}
