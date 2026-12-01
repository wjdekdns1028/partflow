package com.daun.partflow.integration.domain;

/** 본사 ERP로 보내는 전표 유형(요구사항 4.7). */
public enum OutboxEventType {
    /** 발주 SENT → 구매오더 */
    PURCHASE_ORDER,
    /** SENT 발주 취소 → 구매오더 취소 */
    PURCHASE_ORDER_CANCEL,
    /** 입고(합격 수량 > 0) → 매입전표 */
    GOODS_RECEIPT,
    /** 차 생산 → 자재출고 전표 */
    PRODUCTION_DONE
}
