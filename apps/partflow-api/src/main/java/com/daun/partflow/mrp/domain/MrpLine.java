package com.daun.partflow.mrp.domain;

import java.time.LocalDateTime;

/** 품목 하나의 MRP 계산 결과. mrp_result의 한 행이 된다. */
public record MrpLine(Long itemId, int lowLevelCode, int grossReq, int onHand, int scheduledReceipt,
        int safetyStock, int netReq, int plannedQty, LocalDateTime needBy, LocalDateTime orderBy, boolean late) {
}
