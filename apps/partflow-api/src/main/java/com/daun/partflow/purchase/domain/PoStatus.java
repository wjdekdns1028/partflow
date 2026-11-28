package com.daun.partflow.purchase.domain;

/** 발주 상태와 허용 전이(요구사항 4.4의 전이표). */
public enum PoStatus {
    CREATED, SENT, ACKED, SHIPPED, PARTIAL, RECEIVED, CANCELED;

    public boolean canTransitionTo(PoStatus next) {
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }
}
