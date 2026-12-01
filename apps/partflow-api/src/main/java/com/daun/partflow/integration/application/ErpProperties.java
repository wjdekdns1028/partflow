package com.daun.partflow.integration.application;

import com.daun.partflow.integration.domain.RetryPolicy;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** partflow.erp.* 설정. 기본값은 application.yml에 있고 요구사항(FR-ERP-01~03)의 값과 같다. */
@ConfigurationProperties("partflow.erp")
public record ErpProperties(String baseUrl, int timeoutMs, Relay relay, Retry retry) {

    public record Relay(boolean enabled, long fixedDelayMs, int batchSize, int parallelism, int lockSeconds) {
    }

    public record Retry(int maxAttempts, long baseMs, long maxMs) {
    }

    public RetryPolicy retryPolicy() {
        return new RetryPolicy(retry.maxAttempts(), retry.baseMs(), retry.maxMs());
    }
}
