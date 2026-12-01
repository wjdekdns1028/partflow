package com.daun.partflow.integration.domain;

import java.time.Duration;

/** ERP 전송 실패 뒤의 재시도 간격과 포기 시점(FR-ERP-03). DB에 의존하지 않는 순수 클래스다. */
public record RetryPolicy(int maxAttempts, long baseMillis, long maxMillis) {

    /** 실패 한 번을 반영한 결과. failed가 true면 더 재시도하지 않는다(FAILED). */
    public record Decision(int retryCount, boolean failed, Duration delay) {
    }

    /**
     * 실패 한 번을 반영한다. retry_count를 먼저 올리고, 그 값이 한도(maxAttempts)에 닿으면 FAILED,
     * 아니면 min(기준 × 2^retry_count, 최대)만큼 기다렸다가 다시 보낸다.
     *
     * <p>기본값(5회, 1초, 60초)이면 2·4·8·16초를 기다리고 다섯 번째 실패에서 포기한다.
     *
     * @param currentRetryCount 이번 실패 전까지의 retry_count
     */
    public Decision afterFailure(int currentRetryCount) {
        int retryCount = currentRetryCount + 1;
        if (retryCount >= maxAttempts) {
            return new Decision(retryCount, true, Duration.ZERO);
        }
        return new Decision(retryCount, false, Duration.ofMillis(backoffMillis(retryCount)));
    }

    private long backoffMillis(int retryCount) {
        // 2^retryCount가 long을 넘지 않게, 최대값에 닿으면 더 곱하지 않는다.
        long delay = baseMillis;
        for (int i = 0; i < retryCount && delay < maxMillis; i++) {
            delay *= 2;
        }
        return Math.min(delay, maxMillis);
    }
}
