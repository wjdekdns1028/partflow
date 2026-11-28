package com.daun.partflow.mrp.domain;

/** 네팅에 필요한 품목 정보와 재고 상황. */
public record ItemPlanningData(Long itemId, int lowLevelCode, int leadTimeHours, int safetyStock, int lotSize,
        int onHand, int scheduledReceipt) {
}
