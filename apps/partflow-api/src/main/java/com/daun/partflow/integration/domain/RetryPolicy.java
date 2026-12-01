package com.daun.partflow.integration.domain;

import java.time.Duration;

/** ERP 전송 실패 뒤의 재시도 간격과 포기 시점(FR-ERP-03). DB에 의존하지 않는 순수 클래스다. */
public record RetryPolicy(int maxAttempts, long baseMillis, long maxMillis) {

    /** 실패 한 번을 반영한 결과. failed가 true면 더 재시도하지 않는다(FAILED). */
    public record Decision(int retryCount, boolean failed, Duration delay) {
    }

    public Decision afterFailure(int currentRetryCount) {
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }
}
