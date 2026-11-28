package com.daun.partflow.purchase.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * 발주 상태와 허용 전이(요구사항 4.4의 전이표).
 *
 * <pre>
 * CREATED → SENT, CANCELED     (발주 전송, 취소)
 * SENT    → ACKED, CANCELED    (협력사 확인, 취소)
 * ACKED   → SHIPPED            (납품 등록)
 * SHIPPED → PARTIAL, RECEIVED  (입고: 잔량 있음 / 없음)
 * PARTIAL → SHIPPED, RECEIVED  (보충 납품 등록, 입고로 잔량 0)
 * </pre>
 */
public enum PoStatus {
    CREATED, SENT, ACKED, SHIPPED, PARTIAL, RECEIVED, CANCELED;

    public boolean canTransitionTo(PoStatus next) {
        return allowedNext().contains(next);
    }

    private Set<PoStatus> allowedNext() {
        return switch (this) {
            case CREATED -> EnumSet.of(SENT, CANCELED);
            case SENT -> EnumSet.of(ACKED, CANCELED);
            case ACKED -> EnumSet.of(SHIPPED);
            case SHIPPED -> EnumSet.of(PARTIAL, RECEIVED);
            case PARTIAL -> EnumSet.of(SHIPPED, RECEIVED);
            case RECEIVED, CANCELED -> EnumSet.noneOf(PoStatus.class);
        };
    }
}
