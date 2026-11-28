package com.daun.partflow.purchase.api;

import java.time.LocalDateTime;

/** late는 서버가 eta > 발주의 need_by로 계산한다. */
public record DeliveryResponse(String deliveryNo, String poNo, String supplierCode, String itemCode, int qty,
        LocalDateTime shippedAt, LocalDateTime eta, String status, boolean late, String poStatus) {
}
