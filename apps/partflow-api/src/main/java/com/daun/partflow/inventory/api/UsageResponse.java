package com.daun.partflow.inventory.api;

import com.daun.partflow.inventory.infra.InventoryMapper.UsageRow;

/** 기간 사용량의 한 행: 품목과 그 기간에 출고(ISSUE)된 수량의 합. */
public record UsageResponse(String itemCode, long qty) {

    public static UsageResponse of(UsageRow row) {
        return new UsageResponse(row.itemCode(), row.qty());
    }
}
