package com.daun.simulator.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.daun.simulator.engine.SimStats;

/**
 * M7 완료 기준 ①: 시드를 고정하고 20배속으로 가상 7일을 완주, errorCount 0건.
 * 라인 정지 횟수는 결과에 기록만 한다(난수에 달려 있어 기준으로 삼지 않는다).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.name=simulator",
        "sim.random-seed=42",
        "sim.speed=20",
        "sim.stop-at=2026-12-08T06:00:00",
        "sim.reset-on-start=true",
        "sim.loop-enabled=true"})
class SevenDayRunTest extends SimE2eTest {

    private static final LocalDateTime STOP_AT = LocalDateTime.parse("2026-12-08T06:00:00");

    @Test
    void 가상_7일을_20배속으로_완주하고_에러가_0건이다() {
        long started = System.nanoTime();

        // 멈춘 이유가 생길 때까지 기다린다: stop-at 도달이거나, 부품다있소가 응답하지 않아 멈췄거나.
        await().atMost(Duration.ofMinutes(20)).pollInterval(Duration.ofMillis(500))
                .until(() -> engine.stoppedReason() != null);
        long seconds = (System.nanoTime() - started) / 1_000_000_000;

        long produced = stat(SimStats.PRODUCED);
        long lineStops = stat(SimStats.LINE_STOPS);
        report("seven-day-run", """
                시드 42, 20배속, 가상 2026-12-01T06:00 ~ %s (실제 %d초)
                에러 건수: %d
                생산 대수: %d (계획 %d건, 주문 %d대)
                라인 정지 횟수: %d (재개 %d) / 부품다있소 이벤트: LINE_STOPPED %d, LINE_RESUMED %d
                발주 확인 %d, 납품 %d, 입고 %d, 클레임 %d, 품질 이슈 %d
                사건: 공급 중단 %d, 물류 지연 %d, 숨은 불량 %d
                멈춘 이유: %s
                """.formatted(engine.now(), seconds, errorCount(), produced, stat(SimStats.PLANS),
                stat(SimStats.PLANNED_VEHICLES), lineStops, stat(SimStats.LINE_RESUMES),
                partflow.count("LineStopped"), partflow.count("LineResumed"), stat(SimStats.ACKS),
                stat(SimStats.DELIVERIES), stat(SimStats.RECEIPTS), stat(SimStats.CLAIMS), stat(SimStats.ISSUES),
                stat(SimStats.HALTS), stat(SimStats.LOGISTICS_DELAYS), stat(SimStats.HIDDEN_DEFECTS),
                engine.stoppedReason()));

        assertThat(engine.now()).isEqualTo(STOP_AT);
        assertThat(engine.stoppedReason()).contains("stop-at");
        assertThat(errorCount()).isZero();
        assertThat(stat(SimStats.STEPS)).isEqualTo(7 * 24);
        // 세계가 실제로 돌았다: 차가 나왔고, 발주가 납품·입고까지 이어졌다
        assertThat(produced).isPositive();
        assertThat(stat(SimStats.RECEIPTS)).isPositive();
        assertThat(partflow.count("CarProduced")).isEqualTo(produced);
        // 시뮬레이터가 응답으로 센 정지·재개 횟수는 부품다있소가 낸 이벤트 수와 같다
        assertThat(lineStops).isEqualTo(partflow.count("LineStopped"));
        assertThat(stat(SimStats.LINE_RESUMES)).isEqualTo(partflow.count("LineResumed"));
    }
}
