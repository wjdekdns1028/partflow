package com.daun.partflow.integration.api;

import java.util.List;
import java.util.Map;

/** 연계 현황 요약: 전체 건수, 상태별 건수, 유형×상태별 건수. */
public record OutboxSummaryResponse(long total, Map<String, Long> byStatus, List<TypeStatus> byType) {

    public record TypeStatus(String eventType, String status, long count) {
    }
}
