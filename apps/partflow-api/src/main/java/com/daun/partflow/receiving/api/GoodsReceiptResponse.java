package com.daun.partflow.receiving.api;

/**
 * 입고 응답(요구사항 7.2). poStatus와 onHandQty는 그 입고 직후의 값이다.
 * 합격 0건이면 lotNo는 null이다.
 */
public record GoodsReceiptResponse(String grNo, String lotNo, int passQty, int failQty, String poNo,
        String poStatus, int onHandQty) {
}
