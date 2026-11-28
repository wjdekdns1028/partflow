package com.daun.partflow.purchase.domain;

import java.time.LocalDateTime;

/** 납품이 등록돼 트럭이 출발했다는 앱 내부 이벤트. WebSocket TRUCK_DEPARTED 방송(M6)은 여기에 붙인다. */
public record TruckDepartedEvent(String deliveryNo, String supplierCode, String itemCode, int qty,
        LocalDateTime shippedAt, LocalDateTime eta, boolean late) {
}
