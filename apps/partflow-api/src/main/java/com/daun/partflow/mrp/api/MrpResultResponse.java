package com.daun.partflow.mrp.api;

import com.daun.partflow.mrp.infra.MrpRows.ResultRow;
import java.time.LocalDateTime;

public record MrpResultResponse(String itemCode, String itemName, int lowLevelCode, int grossReq, int onHand,
        int scheduledReceipt, int safetyStock, int netReq, int plannedQty, LocalDateTime needBy,
        LocalDateTime orderBy, boolean late) {

    public static MrpResultResponse of(ResultRow row) {
        return new MrpResultResponse(row.itemCode(), row.itemName(), row.lowLevelCode(), row.grossReq(),
                row.onHand(), row.scheduledReceipt(), row.safetyStock(), row.netReq(), row.plannedQty(),
                row.needBy(), row.orderBy(), row.late());
    }
}
