package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.daun.partflow.integration.domain.RetryPolicy;
import com.daun.partflow.integration.domain.RetryPolicy.Decision;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * FR-ERP-03: 실패하면 retry_count를 먼저 올리고, 그 값으로 next_retry_at = now + min(2^retry_count, 60)초.
 * retry_count가 5 이상이 되면 FAILED. 기본값은 5회, 기준 1초, 최대 60초.
 */
class RetryPolicyTest {

    static final RetryPolicy DEFAULT = new RetryPolicy(5, 1000, 60_000);

    @ParameterizedTest(name = "지금까지 {0}번 실패 → 이번 실패 뒤 retry_count {1}, {2}초 뒤 재시도")
    @CsvSource({"0, 1, 2", "1, 2, 4", "2, 3, 8", "3, 4, 16"})
    void 첫_네_번의_실패는_2_4_8_16초_뒤에_다시_보낸다(int before, int expectedCount, int expectedSeconds) {
        Decision decision = DEFAULT.afterFailure(before);

        assertThat(decision.retryCount()).isEqualTo(expectedCount);
        assertThat(decision.failed()).isFalse();
        assertThat(decision.delay()).isEqualTo(Duration.ofSeconds(expectedSeconds));
    }

    @Test
    void 다섯_번째_실패에서_FAILED가_된다() {
        Decision decision = DEFAULT.afterFailure(4);

        assertThat(decision.retryCount()).isEqualTo(5);
        assertThat(decision.failed()).isTrue();
    }

    @Test
    void 이미_한도를_넘은_횟수에서_또_실패해도_FAILED다() {
        assertThat(DEFAULT.afterFailure(5).failed()).isTrue();
        assertThat(DEFAULT.afterFailure(9).failed()).isTrue();
    }

    @Test
    void 전송_시도는_모두_다섯_번이다() {
        // 처음 한 번 + 재시도 네 번. 실패를 이어 가며 FAILED가 될 때까지의 시도 횟수를 센다.
        int attempts = 0;
        int retryCount = 0;
        boolean failed = false;
        while (!failed) {
            attempts++;
            Decision decision = DEFAULT.afterFailure(retryCount);
            retryCount = decision.retryCount();
            failed = decision.failed();
        }
        assertThat(attempts).isEqualTo(5);
    }

    @Test
    void 간격은_최대값을_넘지_않는다() {
        // 한도를 넉넉히 늘리면 2^6 = 64초가 60초로 잘린다.
        RetryPolicy longer = new RetryPolicy(20, 1000, 60_000);

        assertThat(longer.afterFailure(4).delay()).isEqualTo(Duration.ofSeconds(32));   // 2^5
        assertThat(longer.afterFailure(5).delay()).isEqualTo(Duration.ofSeconds(60));   // 2^6 = 64 → 60
        assertThat(longer.afterFailure(12).delay()).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void 횟수가_아주_커도_계산이_넘치지_않는다() {
        RetryPolicy huge = new RetryPolicy(1000, 1000, 60_000);

        assertThat(huge.afterFailure(200).delay()).isEqualTo(Duration.ofSeconds(60));
        assertThat(huge.afterFailure(200).failed()).isFalse();
    }

    @Test
    void 기준_시간을_바꾸면_간격이_같은_비율로_바뀐다() {
        // 테스트에서는 기다리는 시간만 줄인다. 횟수와 포기 시점은 같다.
        RetryPolicy fast = new RetryPolicy(5, 10, 200);

        assertThat(fast.afterFailure(0).delay()).isEqualTo(Duration.ofMillis(20));
        assertThat(fast.afterFailure(1).delay()).isEqualTo(Duration.ofMillis(40));
        assertThat(fast.afterFailure(2).delay()).isEqualTo(Duration.ofMillis(80));
        assertThat(fast.afterFailure(3).delay()).isEqualTo(Duration.ofMillis(160));
        assertThat(fast.afterFailure(4).failed()).isTrue();
    }
}
