package com.daun.partflow.receiving.domain;

/**
 * 입고가 처리됐다는 앱 내부 이벤트(당시 재고 포함).
 * Outbox GOODS_RECEIPT 적재(M5, 합격 수량이 있을 때만)와 WebSocket GOODS_RECEIVED 방송(M6)은 여기에 붙인다.
 */
public record GoodsReceivedEvent(Long grId, String grNo, String deliveryNo, String poNo, String lotNo,
        String itemCode, int passQty, int failQty, int onHandQty, java.time.LocalDateTime receivedAt) {
}
