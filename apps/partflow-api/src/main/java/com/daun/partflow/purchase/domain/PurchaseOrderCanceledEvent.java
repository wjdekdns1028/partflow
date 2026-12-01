package com.daun.partflow.purchase.domain;

/**
 * SENT였던 발주가 취소됐다는 앱 내부 이벤트.
 * Outbox PURCHASE_ORDER_CANCEL 적재(M5)는 이 이벤트에 붙인다. CREATED에서 취소하면 발행하지 않는다
 * (ERP에 보낸 적이 없으므로).
 */
public record PurchaseOrderCanceledEvent(Long poId, String poNo, Long supplierId, Long itemId, int qty) {
}
