package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * 연계 테스트, TIMEOUT 모드: ERP가 요청을 저장은 하고 응답만 늦게 준다.
 *
 * <p>전송 타임아웃을 300ms로 줄였다(기본 2초). 타임아웃이 날 때마다 그만큼 기다리므로, 기본값으로는 테스트가
 * 몇 분씩 걸린다. 주입하는 응답 지연(2,500ms)은 이 테스트의 타임아웃과 기본 타임아웃 모두보다 크다.
 *
 * <p>남은 한계: 실행이 아주 느려 정상 응답까지 300ms를 넘기면 그 전표의 시도 번호가 밀려, "같은 시드면 같은
 * 전표가 FAILED"라는 비교가 깨질 수 있다. 최종 SENT 100%와 ERP 중복 0건은 그 경우에도 성립한다(타임아웃이 난
 * 요청도 ERP에는 저장돼 있어 다시 보내면 409를 받는다). 전체 시도 횟수는 이 모드에서 비교하지 않는다.
 */
@TestPropertySource(properties = {
        "partflow.erp.relay.enabled=true",
        "partflow.erp.relay.fixed-delay-ms=20",
        "partflow.erp.timeout-ms=300",
        "partflow.erp.retry.base-ms=10",
        "partflow.erp.retry.max-ms=200"})
class ErpLinkTimeoutTest extends ErpLinkScenario {

    /** 주입하는 응답 지연. 전송 타임아웃(기본 2초, 이 테스트 300ms)보다 크다. */
    static final int TIMEOUT_LATENCY_MS = 2500;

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
}
