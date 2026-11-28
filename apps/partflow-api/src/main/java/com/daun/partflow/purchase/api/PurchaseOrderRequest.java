package com.daun.partflow.purchase.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

/** 수동 발주 요청(FR-PO-03). */
public record PurchaseOrderRequest(@NotBlank String itemCode, @Min(1) int qty, @NotNull LocalDateTime needBy,
        boolean urgent) {
}
