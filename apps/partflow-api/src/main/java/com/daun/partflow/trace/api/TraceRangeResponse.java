package com.daun.partflow.trace.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 기간 기준 추적(FR-KPI-02): 그 기간에 생산된 차 가운데 이 품목이 들어간 차.
 * LOT 기록이 없다고 가정한 리콜 범위(BASELINE)를 계산하는 데 쓴다. vins는 생산 순, 최대 5,000개다.
 */
public record TraceRangeResponse(String itemCode, LocalDateTime from, LocalDateTime to, long count,
        List<String> vins) {
}
