package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

/**
 * 요구사항 8.1 연계 테스트: 가상 ERP 실패율 30%에서 Outbox 1,000건.
 * 기준: 자동 재시도가 끝난 뒤 FAILED 건을 수동 재처리 API로 다시 보내 최종 SENT 100%, ERP 중복 저장 0건.
 *
 * <p>실제 흐름 그대로다: 발주 1,000건을 API로 만들고 전송하면 Outbox에 적재되고, Relay 스케줄러가 실제 가상 ERP 앱에
 * HTTP로 보낸다. 줄인 것은 기다리는 시간뿐이다(전송 타임아웃 300ms, Relay 주기 20ms, 재시도 기준 10ms).
 * 한 번에 20건, 동시 10건, 최대 5번 시도는 기본값 그대로다.
 *
 * <p>가상 ERP의 장애는 hash(시드, 멱등키, 시도 번호)로 정해지므로, 같은 시드면 같은 전표가 같은 시도에서 실패한다.
 * 실행마다 멱등키가 같도록 발주 id를 1부터 다시 매긴다(PURCHASE_ORDER-1 … PURCHASE_ORDER-1000).
 */
@TestPropertySource(properties = {
        "partflow.erp.relay.enabled=true",
        "partflow.erp.relay.fixed-delay-ms=20",
        "partflow.erp.timeout-ms=300",
        "partflow.erp.retry.base-ms=10",
        "partflow.erp.retry.max-ms=200"})
class ErpLinkScenarioTest extends ErpIntegrationTest {

    static final int DOCUMENTS = 1000;
    static final double FAIL_RATE = 0.3;
    static final long SEED = 42;
    /** TIMEOUT 모드의 응답 지연. 전송 타임아웃(기본 2초, 이 테스트 300ms)보다 크다. */
    static final int TIMEOUT_LATENCY_MS = 2500;

    /** 한 번 돌린 결과. */
    record Run(String mode, long seed, List<String> failedKeys, Map<String, Integer> attemptsByFailedKey,
            long erpCountAfterAuto, int totalAttemptsAuto, int manualRounds, long finalSent, long erpCountFinal,
            long elapsedMs) {
    }

    @Test
    void ERROR_500_모드_1000건은_수동_재처리까지_거쳐_전부_SENT가_되고_ERP에_중복이_없다() throws Exception {
        Run first = run("ERROR_500", 0, SEED);
        Run second = run("ERROR_500", 0, SEED);
        Run otherSeed = run("ERROR_500", 0, 7);

        // 최종: 1,000건 전부 SENT, 가상 ERP에는 키 기준 정확히 1,000건(빠진 것도 중복도 없다)
        for (Run run : List.of(first, second, otherSeed)) {
            assertThat(run.finalSent()).isEqualTo(DOCUMENTS);
            assertThat(run.erpCountFinal()).isEqualTo(DOCUMENTS);
        }
        // 자동 재시도만으로는 일부가 FAILED로 남았다(다섯 번 연속 실패한 전표). 수동 재처리가 필요했다.
        assertThat(first.failedKeys()).isNotEmpty();
        assertThat(first.manualRounds()).isGreaterThanOrEqualTo(1);
        // ERROR_500은 실패한 요청을 저장하지 않는다: 자동 재시도 직후 ERP에는 FAILED 건만큼 모자랐다.
        assertThat(first.erpCountAfterAuto()).isEqualTo(DOCUMENTS - first.failedKeys().size());
        // FAILED가 된 전표는 정확히 다섯 번씩 시도됐다.
        assertThat(first.attemptsByFailedKey().values()).containsOnly(5);

        // 같은 시드로 두 번: FAILED가 된 전표가 같다. 전체 시도 횟수도 같다.
        assertThat(second.failedKeys()).isEqualTo(first.failedKeys());
        assertThat(second.totalAttemptsAuto()).isEqualTo(first.totalAttemptsAuto());
        // 시드가 다르면 다른 전표가 실패한다.
        assertThat(otherSeed.failedKeys()).isNotEqualTo(first.failedKeys());
    }

    @Test
    void TIMEOUT_모드_1000건은_ERP가_처리한_뒤_응답만_늦어도_전부_SENT가_되고_ERP에_중복이_없다() throws Exception {
        Run first = run("TIMEOUT", TIMEOUT_LATENCY_MS, SEED);
        Run second = run("TIMEOUT", TIMEOUT_LATENCY_MS, SEED);

        for (Run run : List.of(first, second)) {
            assertThat(run.finalSent()).isEqualTo(DOCUMENTS);
            assertThat(run.erpCountFinal()).isEqualTo(DOCUMENTS);
        }
        assertThat(first.failedKeys()).isNotEmpty();
        // TIMEOUT은 처리는 하고 응답만 늦다: 부품다있소가 FAILED로 본 전표도 ERP에는 이미 저장돼 있었다.
        // 그 뒤 여러 번 다시 보냈지만 ERP의 건수는 1,000건 그대로다(중복 0건).
        assertThat(first.erpCountAfterAuto()).isEqualTo(DOCUMENTS);
        assertThat(first.attemptsByFailedKey().values()).containsOnly(5);

        // 같은 시드로 두 번: FAILED가 된 전표가 같다.
        assertThat(second.failedKeys()).isEqualTo(first.failedKeys());
    }

    private Run run(String mode, int latencyMs, long seed) throws Exception {
        long started = System.currentTimeMillis();

        // 0) 초기화. 발주 id를 1부터 다시 매겨 실행마다 멱등키가 같게 한다.
        dbReset.toSeed();
        jdbc.execute("ALTER TABLE purchase_order AUTO_INCREMENT = 1");
        mockErp.reset();
        mockErp.faults(FAIL_RATE, mode, latencyMs, seed);

        // 1) 발주 1,000건을 만들고 전송한다 → Outbox 1,000건. Relay는 스케줄러가 계속 돌리고 있다.
        for (int i = 1; i <= DOCUMENTS; i++) {
            mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"itemCode\":\"P-BLT\",\"qty\":100,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"))
                    .andExpect(status().isCreated());
            mvc.perform(post("/api/purchase-orders/PO-261201-%04d/send".formatted(i))).andExpect(status().isOk());
        }
        assertThat(count("interface_outbox")).isEqualTo(DOCUMENTS);
        assertThat(jdbc.queryForObject("SELECT MIN(aggregate_id) FROM interface_outbox", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT MAX(aggregate_id) FROM interface_outbox", Long.class)).isEqualTo((long) DOCUMENTS);

        // 2) 자동 재시도가 끝날 때까지 기다린다: 대기·전송 중인 행이 없어질 때까지.
        awaitSettled();
        List<String> failedKeys = jdbc.queryForList(
                "SELECT idempotency_key FROM interface_outbox WHERE status = 'FAILED' ORDER BY aggregate_id", String.class);
        Map<String, Integer> attemptsByFailedKey = new LinkedHashMap<>();
        for (String key : failedKeys) {
            attemptsByFailedKey.put(key, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM interface_log l JOIN interface_outbox o ON o.id = l.outbox_id
                    WHERE o.idempotency_key = ?
                    """, Integer.class, key));
        }
        long erpCountAfterAuto = mockErp.documentCount();
        int totalAttemptsAuto = count("interface_log");
        assertThat(count("interface_outbox WHERE status = 'SENT'")).isEqualTo(DOCUMENTS - failedKeys.size());

        // 3) FAILED 건을 수동 재처리 API로 다시 보낸다. 장애는 그대로라 또 실패할 수 있으므로 없어질 때까지 반복한다.
        int manualRounds = 0;
        while (count("interface_outbox WHERE status = 'FAILED'") > 0) {
            assertThat(manualRounds).as("수동 재처리 반복 횟수").isLessThan(20);
            for (Long id : jdbc.queryForList("SELECT id FROM interface_outbox WHERE status = 'FAILED'", Long.class)) {
                mvc.perform(post("/api/interfaces/outbox/" + id + "/retry")).andExpect(status().isOk());
            }
            awaitSettled();
            manualRounds++;
        }

        // 4) 결과
        long finalSent = count("interface_outbox WHERE status = 'SENT'");
        long erpCountFinal = mockErp.documentCount();
        Run result = new Run(mode, seed, failedKeys, attemptsByFailedKey, erpCountAfterAuto, totalAttemptsAuto,
                manualRounds, finalSent, erpCountFinal, System.currentTimeMillis() - started);
        System.out.printf(
                "ERP_LINK_RESULT mode=%s seed=%d outbox=%d failedAfterAuto=%d failedKeys=%s attemptsOfFailed=%s "
                        + "erpCountAfterAuto=%d attemptsAuto=%d manualRounds=%d finalSent=%d(%.1f%%) erpCountFinal=%d "
                        + "attemptsTotal=%d elapsedMs=%d%n",
                mode, seed, DOCUMENTS, failedKeys.size(), failedKeys, attemptsByFailedKey.values(), erpCountAfterAuto,
                totalAttemptsAuto, manualRounds, finalSent, 100.0 * finalSent / DOCUMENTS, erpCountFinal,
                count("interface_log"), result.elapsedMs());
        return result;
    }

    /** 보낼 것이 남지 않을 때까지(PENDING·RETRY·SENDING이 0건) 기다린다. */
    private void awaitSettled() {
        await().atMost(Duration.ofMinutes(5)).pollInterval(Duration.ofMillis(200))
                .until(() -> count("interface_outbox WHERE status IN ('PENDING', 'RETRY', 'SENDING')") == 0);
    }
}
