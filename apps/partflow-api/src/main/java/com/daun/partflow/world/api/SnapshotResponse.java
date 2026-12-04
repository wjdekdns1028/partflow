package com.daun.partflow.world.api;

import java.time.LocalDateTime;
import java.util.List;

import com.daun.partflow.world.infra.WorldMapper.InTransitRow;
import com.daun.partflow.world.infra.WorldMapper.OpenIssueRow;
import com.daun.partflow.world.infra.WorldMapper.SupplierRow;
import com.daun.partflow.world.infra.WorldMapper.VehicleRow;

/**
 * GET /api/world/snapshot (요구사항 6.6). 3D 월드가 시작할 때와 재연결할 때 받는 현재 상태.
 * kpi는 시뮬레이터가 마지막으로 보낸 실적이고, 받은 적이 없으면 null이다.
 */
public record SnapshotResponse(LocalDateTime simTime, int speed, Line line, long producedTotal,
        List<SupplierRow> suppliers, List<InTransitRow> inTransit, List<VehicleRow> recentVehicles,
        List<OpenIssueRow> openIssues, List<Suspect> suspects, KpiRequest kpi) {

    /** 의심 LOT. GET /api/quality/suspects와 같은 목록이다(FR-QA-04). */
    public record Suspect(String lotNo, String supplierCode, long claimCount) {
    }

    public record Line(String status, String reason) {
    }
}
