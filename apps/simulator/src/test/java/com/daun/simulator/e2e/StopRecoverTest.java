package com.daun.simulator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.daun.simulator.agent.EventAgent;
import com.daun.simulator.agent.LineAgent;
import com.daun.simulator.engine.SimStats;

/**
 * M7 완료 기준 ②: 공급 중단을 수동 주입해 LINE_STOPPED가 나고, 입고 뒤 LINE_RESUMED가 나는 것을 확인.
 *
 * <p>모터 협력사(SUP-04 동아전장)의 출하를 계속 막아 모터 재고(시드 48대분)를 바닥낸다. 라인이 서면 중단을
 * 더 연장하지 않는다. 중단이 끝나 밀린 납품이 입고되면 라인이 다시 돈다. 랜덤 사건은 끄고, 스텝은 테스트가
 * 직접 실행한다(어느 가상 시각에 무엇을 주입했는지가 정확해야 한다).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.name=simulator",
        "sim.random-seed=42",
        "sim.speed=MAX",
        "sim.reset-on-start=false",
        "sim.loop-enabled=false",
        "sim.events.halt-rate=0",
        "sim.events.logistics-delay-rate=0",
        "sim.events.hidden-defect-rate=0"})
class StopRecoverTest extends SimE2eTest {

    private static final String MOTOR_SUPPLIER = "SUP-04";
    private static final int REHALT_EVERY_STEPS = 12;       // 중단은 24시간이다. 끝나기 전에 연장한다
    private static final int MAX_STEPS_TO_STOP = 24 * 10;
    private static final int MAX_STEPS_TO_RESUME = 24 * 4;

    @Autowired
    EventAgent events;

    private void halt() {
        engine.between(context -> events.inject(context, EventAgent.SUPPLIER_HALT, MOTOR_SUPPLIER, null));
    }

    @Test
    void 공급_중단으로_라인이_서고_입고_뒤에_다시_돈다() {
        engine.reset();
        assertThat(engine.initialized()).isTrue();

        // 1) 모터 공급을 막은 채로 라인이 설 때까지 돌린다
        int steps = 0;
        while (stat(SimStats.LINE_STOPS) == 0 && steps < MAX_STEPS_TO_STOP) {
            if (steps % REHALT_EVERY_STEPS == 0) {
                halt();
            }
            assertThat(engine.step()).as("스텝 %d (%s)", steps, engine.stoppedReason()).isTrue();
            steps++;
        }
        assertThat(stat(SimStats.LINE_STOPS)).as("라인 정지").isEqualTo(1);
        LocalDateTime stoppedAt = world.firstMark(LineAgent.MARK_STOPPED).at();
        long producedBeforeStop = stat(SimStats.PRODUCED);
        long receiptsBeforeResume = stat(SimStats.RECEIPTS);

        assertThat(partflow.count("LineStopped")).isEqualTo(1);
        assertThat(partflow.count("LineResumed")).isZero();
        assertThat(partflow.get("/api/line-status").path("status").asText()).isEqualTo("STOPPED");
        // 모자란 품목은 모터다
        var stopped = partflow.eventsOf(com.daun.partflow.production.domain.ProductionEvents.LineStopped.class).get(0);
        assertThat(stopped.missing().toString()).contains("P-MTR");
        assertThat(world.supplier(MOTOR_SUPPLIER).haltedAt(engine.now())).isTrue();

        // 2) 중단을 더 연장하지 않는다. 중단이 끝나면 밀린 납품이 나가고, 입고되면 라인이 재개된다
        int more = 0;
        while (stat(SimStats.LINE_RESUMES) == 0 && more < MAX_STEPS_TO_RESUME) {
            assertThat(engine.step()).as("스텝 %d (%s)", steps + more, engine.stoppedReason()).isTrue();
            more++;
        }
        assertThat(stat(SimStats.LINE_RESUMES)).as("라인 재개").isEqualTo(1);
        LocalDateTime resumedAt = world.firstMark(LineAgent.MARK_RESUMED).at();

        assertThat(partflow.count("LineStopped")).isEqualTo(1);        // 정지 중 재시도마다 다시 내지 않는다
        assertThat(partflow.count("LineResumed")).isEqualTo(1);
        assertThat(partflow.get("/api/line-status").path("status").asText()).isEqualTo("RUNNING");
        assertThat(resumedAt).isAfter(stoppedAt);
        assertThat(stat(SimStats.RECEIPTS)).as("재개 전에 입고가 있었다").isGreaterThan(receiptsBeforeResume);
        assertThat(stat(SimStats.PRODUCED)).isGreaterThan(producedBeforeStop);
        assertThat(world.supplier(MOTOR_SUPPLIER).haltedAt(resumedAt)).isFalse();
        assertThat(errorCount()).isZero();

        report("stop-recover", """
                시드 42, 랜덤 사건 없음, SUP-04(모터) 공급 중단을 12시간마다 연장
                LINE_STOPPED: %s (생산 %d대 뒤, 모자란 품목 %s)
                LINE_RESUMED: %s (정지 %s)
                부품다있소 이벤트: LINE_STOPPED %d, LINE_RESUMED %d / 에러 건수: %d
                """.formatted(stoppedAt, producedBeforeStop, stopped.missing(), resumedAt, hours(stoppedAt, resumedAt),
                partflow.count("LineStopped"), partflow.count("LineResumed"), errorCount()));
    }
}
