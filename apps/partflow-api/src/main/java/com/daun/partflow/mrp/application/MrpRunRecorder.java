package com.daun.partflow.mrp.application;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.common.sequence.NumberSequence;
import com.daun.partflow.mrp.domain.MrpRun;
import com.daun.partflow.mrp.domain.MrpRunStatus;
import com.daun.partflow.mrp.infra.MrpMapper;
import com.daun.partflow.mrp.infra.MrpRunRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * mrp_run 행의 시작·종료 기록. 배치 잡은 트랜잭션 밖에서 돌려야 해서,
 * 앞뒤의 짧은 트랜잭션을 이 클래스로 떼어 냈다.
 */
@Component
public class MrpRunRecorder {

    private final MrpRunRepository runRepository;
    private final MrpMapper mrpMapper;
    private final NumberSequence numberSequence;
    private final MrpProperties properties;
    private final JdbcTemplate jdbc;
    private final Clock systemClock;

    public MrpRunRecorder(MrpRunRepository runRepository, MrpMapper mrpMapper, NumberSequence numberSequence,
            MrpProperties properties, JdbcTemplate jdbc, Clock systemClock) {
        this.runRepository = runRepository;
        this.mrpMapper = mrpMapper;
        this.numberSequence = numberSequence;
        this.properties = properties;
        this.jdbc = jdbc;
        this.systemClock = systemClock;
    }

    /** 새 실행을 RUNNING으로 기록한다. 이미 실행 중이면 409 MRP_RUNNING. */
    @Transactional
    public MrpRun begin(LocalDateTime baseAt) {
        requireNoneRunning();
        String runNo = numberSequence.next("MRP", baseAt.toLocalDate(), 3);
        return runRepository.save(MrpRun.start(runNo, baseAt, properties.horizonHours(), realNow()));
    }

    /** 실패한 실행을 같은 행으로 다시 시작한다: RUNNING으로 바꾸고 기존 결과를 지운다. */
    @Transactional
    public MrpRun beginRestart(String runNo) {
        // 잠금이 트랜잭션의 첫 문장이어야 그 뒤의 조회가 최신 모습을 본다(일반 조회는 첫 조회 시점만 본다).
        requireNoneRunning();
        MrpRun run = runRepository.findByRunNo(runNo)
                .orElseThrow(() -> BusinessException.notFound("MRP 실행", runNo));
        run.restart(realNow());
        mrpMapper.deleteResults(run.getId());
        return run;
    }

    @Transactional
    public MrpRun complete(Long runId) {
        MrpRun run = runRepository.findById(runId).orElseThrow();
        run.complete(mrpMapper.countPlannedOrders(runId), realNow());
        return run;
    }

    @Transactional
    public MrpRun fail(Long runId, String error) {
        MrpRun run = runRepository.findById(runId).orElseThrow();
        run.fail(error, realNow());
        return run;
    }

    /** 앱 시작 때 부른다: RUNNING으로 남은 실행을 FAILED로 바꾼다(단일 인스턴스 전제). */
    @Transactional
    public int failStaleRuns() {
        var stale = runRepository.findByStatus(MrpRunStatus.RUNNING);
        stale.forEach(run -> run.fail("앱이 다시 시작되어 중단된 실행입니다", realNow()));
        return stale.size();
    }

    /**
     * 동시에 하나만 실행(FR-MRP-01). 1행짜리 business_clock을 잠가 "확인 후 기록"을 직렬화한다.
     * 두 요청이 동시에 와도 한쪽만 RUNNING 행을 만들 수 있다.
     */
    private void requireNoneRunning() {
        jdbc.queryForObject("SELECT id FROM business_clock WHERE id = 1 FOR UPDATE", Integer.class);
        if (runRepository.existsByStatus(MrpRunStatus.RUNNING)) {
            throw new BusinessException(ErrorCode.MRP_RUNNING);
        }
    }

    private LocalDateTime realNow() {
        return LocalDateTime.now(systemClock);
    }
}
