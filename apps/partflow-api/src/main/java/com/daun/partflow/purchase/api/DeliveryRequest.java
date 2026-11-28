package com.daun.partflow.purchase.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** 납품 등록 요청(FR-DLV-01). deliveryNo는 협력사가 붙이는 번호이고 멱등키다. */
public record DeliveryRequest(@NotBlank @Size(max = 30) String deliveryNo, @NotBlank String poNo, @Min(1) int qty,
        @NotNull LocalDateTime shippedAt, @NotNull LocalDateTime eta) {
}
