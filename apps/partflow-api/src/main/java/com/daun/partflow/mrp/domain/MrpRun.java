package com.daun.partflow.mrp.domain;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * MRP 실행 한 번의 기록. base_at은 가상 시각, started_at·finished_at은 실제 시각이다.
 * 실패한 실행을 재시작하면 같은 행(같은 runNo)을 다시 쓴다.
 */
@Entity
@Table(name = "mrp_run")
public class MrpRun {

    private static final int MAX_ERROR_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_no", nullable = false, unique = true, length = 30)
    private String runNo;

    @Column(name = "base_at", nullable = false)
    private LocalDateTime baseAt;

    @Column(name = "horizon_hours", nullable = false)
    private int horizonHours;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private MrpRunStatus status;

    @Column(name = "planned_order_count")
    private Integer plannedOrderCount;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    protected MrpRun() {
    }

    public static MrpRun start(String runNo, LocalDateTime baseAt, int horizonHours, LocalDateTime startedAt) {
        MrpRun run = new MrpRun();
        run.runNo = runNo;
        run.baseAt = baseAt;
        run.horizonHours = horizonHours;
        run.status = MrpRunStatus.RUNNING;
        run.startedAt = startedAt;
        return run;
    }

    /** FAILED인 실행만 다시 시작할 수 있다. 기준 시각과 runNo는 그대로 둔다. */
    public void restart(LocalDateTime startedAt) {
        if (status != MrpRunStatus.FAILED) {
            throw new BusinessException(ErrorCode.INVALID_STATE,
                    "MRP 실행 " + runNo + "은(는) " + status + " 상태라 재시작할 수 없습니다");
        }
        this.status = MrpRunStatus.RUNNING;
        this.startedAt = startedAt;
        this.finishedAt = null;
        this.durationMs = null;
        this.plannedOrderCount = null;
        this.lastError = null;
    }

    public void complete(int plannedOrderCount, LocalDateTime finishedAt) {
        this.status = MrpRunStatus.COMPLETED;
        this.plannedOrderCount = plannedOrderCount;
        finish(finishedAt);
    }

    public void fail(String error, LocalDateTime finishedAt) {
        this.status = MrpRunStatus.FAILED;
        this.lastError = error == null || error.length() <= MAX_ERROR_LENGTH
                ? error : error.substring(0, MAX_ERROR_LENGTH);
        finish(finishedAt);
    }

    private void finish(LocalDateTime finishedAt) {
        this.finishedAt = finishedAt;
        this.durationMs = Duration.between(startedAt, finishedAt).toMillis();
    }

    public Long getId() {
        return id;
    }

    public String getRunNo() {
        return runNo;
    }

    public LocalDateTime getBaseAt() {
        return baseAt;
    }

    public int getHorizonHours() {
        return horizonHours;
    }

    public MrpRunStatus getStatus() {
        return status;
    }

    public Integer getPlannedOrderCount() {
        return plannedOrderCount;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }

    public String getLastError() {
        return lastError;
    }
}
