package com.daun.partflow.mrp.infra;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** MrpMapper가 주고받는 행. MyBatis가 생성자 인자 이름으로 채운다. */
public final class MrpRows {

    private MrpRows() {
    }

    /** Step 1 입력: 기간 안에 납기가 오는 열린 계획과 남은 수량. */
    public record PlanDemand(Long planId, Long specId, Long fgItemId, int remainingQty, LocalDateTime dueAt) {
    }

    /** Step 1 출력: 품목별 총소요(mrp_result에 먼저 넣어 둔다). */
    public record GrossRow(Long itemId, int lowLevelCode, int grossReq, LocalDateTime needBy) {
    }

    /** Step 2 입력: 총소요에 품목 정보·현재고·입고예정을 붙인 것. */
    public record NettingInput(Long resultId, Long itemId, int lowLevelCode, int leadTimeHours, int safetyStock,
            int lotSize, int grossReq, LocalDateTime needBy, int onHand, int scheduledReceipt) {
    }

    /** Step 2 출력: 네팅 결과로 mrp_result를 채운다. */
    public record NettedRow(Long resultId, int onHand, int scheduledReceipt, int safetyStock, int netReq,
            int plannedQty, LocalDateTime orderBy, boolean late) {
    }

    /** Step 3 입력: 발주량이 있는 품목과 기본 협력사·단가(없으면 null). */
    public record ReleaseCandidate(Long itemId, String itemCode, Long supplierId, String supplierCode,
            BigDecimal unitPrice,
            int plannedQty, LocalDateTime needBy, LocalDateTime orderBy, boolean late) {
    }

    /** 결과 조회용. */
    public record ResultRow(String itemCode, String itemName, int lowLevelCode, int grossReq, int onHand,
            int scheduledReceipt, int safetyStock, int netReq, int plannedQty, LocalDateTime needBy,
            LocalDateTime orderBy, boolean late) {
    }
}
