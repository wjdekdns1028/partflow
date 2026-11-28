package com.daun.partflow.receiving.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** 입고 요청(FR-GR-01). passQty + failQty는 납품 수량과 같아야 한다. */
public record GoodsReceiptRequest(@NotBlank String deliveryNo, @Min(0) int passQty, @Min(0) int failQty) {
}
