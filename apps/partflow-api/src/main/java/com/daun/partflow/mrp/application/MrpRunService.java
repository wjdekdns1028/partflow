package com.daun.partflow.mrp.application;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.mrp.api.MrpResultResponse;
import com.daun.partflow.mrp.api.MrpRunResponse;
import com.daun.partflow.mrp.batch.MrpJobParams;
import com.daun.partflow.mrp.domain.MrpRun;
import com.daun.partflow.mrp.infra.MrpMapper;
import com.daun.partflow.mrp.infra.MrpRunRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * MRP 실행(FR-MRP-01·05). 실행은 동기다: 잡이 끝난 뒤에 돌아온다.
 *
 * <p>순서: (짧은 트랜잭션) RUNNING 기록 → (트랜잭션 밖) mrpJob 실행 → (짧은 트랜잭션) COMPLETED·FAILED 기록.
 * 이 클래스의 메서드에는 트랜잭션을 걸지 않는다. Spring Batch는 트랜잭션 안에서 잡을 시작할 수 없다.
 */
@Service
public class MrpRunService {

    private static final Logger log = LoggerFactory.getLogger(MrpRunService.class);

    private final MrpRunRecorder recorder;
    private final MrpRunRepository runRepository;
    private final MrpMapper mrpMapper;
    private final JobLauncher jobLauncher;
    private final Job mrpJob;
    private final BusinessClock businessClock;
    private final Clock systemClock;
    /** partflow_mrp_duration_seconds: 잡 하나가 걸린 실제 시간(8.3). */
    private final Timer duration;

    public MrpRunService(MrpRunRecorder recorder, MrpRunRepository runRepository, MrpMapper mrpMapper,
            JobLauncher jobLauncher, Job mrpJob, BusinessClock businessClock, Clock systemClock,
            MeterRegistry meterRegistry) {
        this.recorder = recorder;
        this.runRepository = runRepository;
        this.mrpMapper = mrpMapper;
        this.jobLauncher = jobLauncher;
        this.mrpJob = mrpJob;
        this.businessClock = businessClock;
        this.systemClock = systemClock;
        this.duration = Timer.builder("partflow.mrp.duration").description("MRP 실행 시간")
                .register(meterRegistry);
    }

    /** 수동 실행. 기준 시각은 업무 시계의 현재 시각이다. */
    public MrpRun runNow() {
        return runAt(businessClock.now());
    }

    /** 주어진 기준 시각으로 새로 실행한다(시계 트리거가 쓴다). */
    public MrpRun runAt(LocalDateTime baseAt) {
        return execute(recorder.begin(baseAt));
    }

    /** 실패한 실행을 같은 runNo로 다시 돌린다. 기준 시각은 처음 것을 그대로 쓴다. */
    public MrpRun restart(String runNo) {
        return execute(recorder.beginRestart(runNo));
    }

    private MrpRun execute(MrpRun run) {
        Timer.Sample sample = Timer.start();
        try {
            return launch(run);
        } finally {
            sample.stop(duration);
        }
    }

    private MrpRun launch(MrpRun run) {
        try {
            JobExecution execution = jobLauncher.run(mrpJob, jobParameters(run));
            if (execution.getStatus() == BatchStatus.COMPLETED) {
                return recorder.complete(run.getId());
            }
            String error = execution.getAllFailureExceptions().stream().findFirst()
                    .map(MrpRunService::rootMessage).orElse("배치 상태: " + execution.getStatus());
            log.warn("MRP 실행 {} 실패: {}", run.getRunNo(), error);
            return recorder.fail(run.getId(), error);
        } catch (Exception e) {
            log.error("MRP 실행 {}을(를) 시작하지 못했습니다", run.getRunNo(), e);
            return recorder.fail(run.getId(), rootMessage(e));
        }
    }

    private JobParameters jobParameters(MrpRun run) {
        return new JobParametersBuilder()
                .addString(MrpJobParams.RUN_NO, run.getRunNo())
                .addLong(MrpJobParams.RUN_ID, run.getId(), false)
                .addString(MrpJobParams.BASE_AT, run.getBaseAt().toString(), false)
                // 재시도마다 다른 값이라, 같은 runNo라도 배치에는 새 실행으로 등록된다(처음부터 다시 계산).
                .addLong(MrpJobParams.LAUNCH_ID, systemClock.millis())
                .toJobParameters();
    }

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }

    // ---------- 조회(FR-MRP-07) ----------

    public PageResponse<MrpRunResponse> runs(int page, int size) {
        return PageResponse.of(
                runRepository.findAll(PageResponse.pageable(page, size, Sort.by(Sort.Direction.DESC, "id"))),
                MrpRunResponse::of);
    }

    public PageResponse<MrpResultResponse> results(String runNo, int page, int size) {
        MrpRun run = runRepository.findByRunNo(runNo)
                .orElseThrow(() -> BusinessException.notFound("MRP 실행", runNo));
        int pageSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
        int pageNo = Math.max(page, 0);
        long total = mrpMapper.countResults(run.getId());
        List<MrpResultResponse> content = mrpMapper.findResults(run.getId(), (long) pageNo * pageSize, pageSize)
                .stream().map(MrpResultResponse::of).toList();
        return new PageResponse<>(content, pageNo, pageSize, total, (int) Math.ceil((double) total / pageSize));
    }
}
