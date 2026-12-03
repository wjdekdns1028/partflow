package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * 연계 테스트, ERROR_500 모드: ERP가 요청을 저장하지 않고 500을 준다.
 *
 * <p>줄인 것은 Relay 주기(20ms)와 재시도 간격(기준 10ms)뿐이다. 전송 타임아웃은 기본값(2초) 그대로 둔다.
 * 이 모드는 타임아웃을 보는 테스트가 아니고, 타임아웃을 짧게 잡으면 실행이 느린 환경에서 정상 응답까지
 * 타임아웃으로 처리돼 시도 횟수가 달라진다(CI에서 한 번 그렇게 실패했다).
 */
@TestPropertySource(properties = {
        "partflow.erp.relay.enabled=true",
        "partflow.erp.relay.fixed-delay-ms=20",
        "partflow.erp.retry.base-ms=10",
        "partflow.erp.retry.max-ms=200"})
class ErpLinkError500Test extends ErpLinkScenario {

    @Test
    void ERROR_500_모드_1000건은_수동_재처리까지_거쳐_전부_SENT가_되고_ERP에_중복이_없다() throws Exception {
        Run first = run("ERROR_500", 0, SEED);
        Run second = run("ERROR_500", 0, SEED);
        Run otherSeed = run("ERROR_500", 0, 7);

        // 전제: 주입한 500 말고는 실패가 없었다. 이 단언이 깨지면 아래의 재현성 비교는 의미가 없다
        // (실행 환경이 느려 실제 타임아웃이 났거나, 같은 전표를 두 번 보냈다는 뜻이다).
        for (Run run : List.of(first, second, otherSeed)) {
            assertThat(run.transportErrors()).as("응답을 받지 못한 전송 수(시드 %d)", run.seed()).isZero();
            assertThat(run.duplicateResponses()).as("ERP의 409 응답 수(시드 %d)", run.seed()).isZero();
        }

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
}
