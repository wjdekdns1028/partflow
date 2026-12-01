package com.daun.partflow.purchase.domain;

import java.time.LocalDateTime;

/** 협력사 통보가 들어왔다는 앱 내부 이벤트. WebSocket SUPPLIER_NOTICE 방송(M6)은 여기에 붙인다. */
public record SupplierNoticeEvent(String supplierCode, String type, LocalDateTime fromAt, LocalDateTime toAt) {
}
