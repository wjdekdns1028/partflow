package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;

/**
 * 요구사항 8.1 연계 테스트의 공통 부분: 가상 ERP 실패율 30%에서 Outbox 1,000건.
 * 기준: 자동 재시도가 끝난 뒤 FAILED 건을 수동 재처리 API로 다시 보내 최종 SENT 100%, ERP 중복 저장 0건.
 *
 * <p>실제 흐름 그대로다: 발주 1,000건을 API로 만들고 전송하면 Outbox에 적재되고, Relay 스케줄러가 실제 가상 ERP 앱에
 * HTTP로 보낸다. 한 번에 20건, 동시 10건, 최대 5번 시도는 기본값 그대로다. 줄인 시간 값은 모드별 테스트에 적었다.
 *
 * <p>가상 ERP의 장애는 hash(시드, 멱등키, 시도 번호)로 정해지므로, 같은 시드면 같은 전표가 같은 시도에서 실패한다.
 * 실행마다 멱등키가 같도록 발주 id를 1부터 다시 매긴다(PURCHASE_ORDER-1 … PURCHASE_ORDER-1000).
 *
 * <p>이 재현성은 "주입한 장애 말고는 실패가 없다"는 전제 위에 있다. 실제로 타임아웃이 나면 그 전표의 시도 번호가
 * 밀려 결과가 달라진다. 그래서 모드마다 전송 타임아웃을 따로 정한다(ErpLinkError500Test, ErpLinkTimeoutTest).
 */
abstract class ErpLinkScenario extends ErpIntegrationTest {

    static final int DOCUMENTS = 1000;
    static final double FAIL_RATE = 0.3;
    static final long SEED = 42;

    /**
     * 한 번 돌린 결과. transportErrors는 자동 재시도 동안 응답을 받지 못한 전송 수(타임아웃·연결 오류),
     * duplicateResponses는 ERP가 "이미 받은 전표"(409)라고 답한 수다.
     */
    record Run(String mode, long seed, List<String> failedKeys, Map<String, Integer> attemptsByFailedKey,
            long erpCountAfterAuto, int totalAttemptsAuto, int transportErrors, int duplicateResponses,
            int manualRounds, long finalSent, long erpCountFinal, long elapsedMs) {
    }

    protected Run run(String mode, int latencyMs, long seed) throws Exception {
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
        int transportErrors = count("interface_log WHERE http_status IS NULL");
        int duplicateResponses = count("interface_log WHERE http_status = 409");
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
                transportErrors, duplicateResponses, manualRounds, finalSent, erpCountFinal,
                System.currentTimeMillis() - started);
        System.out.printf(
                "ERP_LINK_RESULT mode=%s seed=%d outbox=%d failedAfterAuto=%d failedKeys=%s attemptsOfFailed=%s "
                        + "erpCountAfterAuto=%d attemptsAuto=%d transportErrors=%d duplicateResponses=%d manualRounds=%d "
                        + "finalSent=%d(%.1f%%) erpCountFinal=%d "
                        + "attemptsTotal=%d elapsedMs=%d%n",
                mode, seed, DOCUMENTS, failedKeys.size(), failedKeys, attemptsByFailedKey.values(), erpCountAfterAuto,
                totalAttemptsAuto, transportErrors, duplicateResponses, manualRounds, finalSent,
                100.0 * finalSent / DOCUMENTS, erpCountFinal,
                count("interface_log"), result.elapsedMs());
        return result;
    }

    /** 보낼 것이 남지 않을 때까지(PENDING·RETRY·SENDING이 0건) 기다린다. */
    private void awaitSettled() {
        await().atMost(Duration.ofMinutes(5)).pollInterval(Duration.ofMillis(200))
                .until(() -> count("interface_outbox WHERE status IN ('PENDING', 'RETRY', 'SENDING')") == 0);
    }
}
