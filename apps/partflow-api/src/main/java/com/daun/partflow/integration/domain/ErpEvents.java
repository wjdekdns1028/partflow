package com.daun.partflow.integration.domain;

/** ERP 연계의 앱 내부 이벤트. WebSocket ERP_SENT·ERP_FAILED 방송(M6)은 여기에 붙인다. */
public final class ErpEvents {

    private ErpEvents() {
    }

    public record Sent(Long outboxId, String eventType, String idempotencyKey) {
    }

    /** 자동 재시도를 끝내고 FAILED가 됐다. */
    public record Failed(Long outboxId, String eventType, int retryCount, String lastError) {
    }
}
