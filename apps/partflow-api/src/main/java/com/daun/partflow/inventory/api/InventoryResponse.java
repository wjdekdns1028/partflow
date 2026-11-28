package com.daun.partflow.inventory.api;

import com.daun.partflow.inventory.infra.InventoryMapper.InventoryRow;

public record InventoryResponse(String itemCode, String itemName, int onHandQty) {

    public static InventoryResponse of(InventoryRow row) {
        return new InventoryResponse(row.itemCode(), row.itemName(), row.onHandQty());
    }
}
