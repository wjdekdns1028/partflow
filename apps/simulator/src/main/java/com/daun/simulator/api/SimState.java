package com.daun.simulator.api;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.daun.simulator.client.PartflowDtos.LineStatus;

/**
 * GET /sim/state 응답(5.5).
 *
 * @param speed         "0", "1", "5", "20", "MAX"
 * @param lineStatus    부품다있소 GET /api/line-status의 응답 그대로. 조회하지 못하면 null
 * @param stats         누적 수치(생산 대수, 라인 정지·재개 횟수 등)
 * @param stoppedReason 시계가 멈춘 이유. 멈추지 않았거나 사용자가 멈췄으면 null
 */
public record SimState(LocalDateTime simTime, String speed, boolean initialized, LineStatus lineStatus,
        int pendingTasks, List<SupplierStatus> suppliers, long errorCount, Map<String, Long> stats,
        String stoppedReason) {

    public record SupplierStatus(String code, String name, boolean halted, LocalDateTime haltedUntil,
            int inTransit) {
    }
}
