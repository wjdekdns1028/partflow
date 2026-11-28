package com.daun.partflow.purchase.domain;

/** 발주 상태(요구사항 4.4의 전이표). M2는 CREATED → SENT만 쓰고, 나머지 전이는 M3에서 만든다. */
public enum PoStatus {
    CREATED, SENT, ACKED, SHIPPED, PARTIAL, RECEIVED, CANCELED
}
