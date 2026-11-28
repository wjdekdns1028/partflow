package com.daun.partflow.master.api;

import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.domain.ItemType;
import com.daun.partflow.master.domain.ProcurementType;

public record ItemResponse(
        String itemCode, String shortCode, String name, ItemType itemType, ProcurementType procurementType,
        int leadTimeHours, int safetyStock, int lotSize, int lowLevelCode, String defaultSupplierCode,
        boolean active) {

    public static ItemResponse of(Item item, String defaultSupplierCode) {
        return new ItemResponse(item.getItemCode(), item.getShortCode(), item.getName(), item.getItemType(),
                item.getProcurementType(), item.getLeadTimeHours(), item.getSafetyStock(), item.getLotSize(),
                item.getLowLevelCode(), defaultSupplierCode, item.isActive());
    }
}
