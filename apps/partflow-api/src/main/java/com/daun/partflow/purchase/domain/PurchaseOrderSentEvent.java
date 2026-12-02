package com.daun.partflow.purchase.domain;

import java.time.LocalDateTime;

/**
 * 발주가 SENT가 됐다는 앱 내부 이벤트.
 * Outbox 적재(M5)와 WebSocket PO_SENT 방송(M6)은 이 이벤트에 붙인다.
 */
public record PurchaseOrderSentEvent(Long poId, String poNo, Long supplierId, String supplierCode, Long itemId,
        String itemCode, int qty, LocalDateTime needBy) {
}
