package com.daun.partflow.inventory.api;

import com.daun.partflow.inventory.infra.InventoryMapper.LotRow;
import java.time.LocalDateTime;

public record LotResponse(String lotNo, String itemCode, String supplierCode, int receivedQty, int remainingQty,
        String status, LocalDateTime receivedAt) {

    public static LotResponse of(LotRow row) {
        return new LotResponse(row.lotNo(), row.itemCode(), row.supplierCode(), row.receivedQty(),
                row.remainingQty(), row.status(), row.receivedAt());
    }
}
