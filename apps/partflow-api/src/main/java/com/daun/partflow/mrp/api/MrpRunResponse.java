package com.daun.partflow.mrp.api;

import com.daun.partflow.mrp.domain.MrpRun;
import com.daun.partflow.mrp.domain.MrpRunStatus;
import java.time.LocalDateTime;

/** baseAt은 가상 시각, startedAt·finishedAt은 실제 시각이다. */
public record MrpRunResponse(String runNo, LocalDateTime baseAt, int horizonHours, MrpRunStatus status,
        Integer plannedOrderCount, Long durationMs, String lastError, LocalDateTime startedAt,
        LocalDateTime finishedAt) {

    public static MrpRunResponse of(MrpRun run) {
        return new MrpRunResponse(run.getRunNo(), run.getBaseAt(), run.getHorizonHours(), run.getStatus(),
                run.getPlannedOrderCount(), run.getDurationMs(), run.getLastError(), run.getStartedAt(),
                run.getFinishedAt());
    }
}
