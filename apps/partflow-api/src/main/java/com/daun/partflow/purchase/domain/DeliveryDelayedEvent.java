package com.daun.partflow.purchase.domain;

import java.time.LocalDateTime;

/** 납품의 도착 예정 시각이 늦춰졌다는 앱 내부 이벤트. WebSocket DELIVERY_DELAYED 방송(M6)은 여기에 붙인다. */
public record DeliveryDelayedEvent(String deliveryNo, LocalDateTime eta, boolean late) {
}
