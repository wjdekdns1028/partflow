package com.daun.partflow.integration.domain;

/**
 * 전송 대기 행의 상태.
 * PENDING(처음 대기) → SENDING(전송 중) → SENT(완료) 또는 RETRY(다시 대기) → … → FAILED(자동 재시도 끝).
 */
public enum OutboxStatus {
    PENDING, RETRY, SENDING, SENT, FAILED
}
