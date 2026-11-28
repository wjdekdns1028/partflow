package com.daun.partflow.purchase.api;

import java.time.LocalDateTime;

/** supplierStatus는 통보를 반영한 뒤의 협력사 상태다. */
public record SupplierNoticeResponse(Long noticeId, String supplierCode, String type, LocalDateTime fromAt,
        LocalDateTime toAt, String message, String supplierStatus) {
}
