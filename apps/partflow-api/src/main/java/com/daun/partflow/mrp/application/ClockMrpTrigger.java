package com.daun.partflow.mrp.application;

import com.daun.partflow.clock.domain.MrpTrigger;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.mrp.domain.MrpRun;
import java.time.LocalDateTime;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** 시계가 MRP 경계를 넘었을 때 MRP를 동기로 돌린다(FR-CLK-03). */
@Component
public class ClockMrpTrigger implements MrpTrigger {

    private static final Logger log = LoggerFactory.getLogger(ClockMrpTrigger.class);

    private final MrpRunService mrpRunService;
    private final MrpProperties properties;

    public ClockMrpTrigger(MrpRunService mrpRunService, MrpProperties properties) {
        this.mrpRunService = mrpRunService;
        this.properties = properties;
    }

    @Override
    public Optional<Result> runAt(LocalDateTime baseAt) {
        if (!properties.enabled()) {
            return Optional.empty();
        }
        try {
            MrpRun run = mrpRunService.runAt(baseAt);
            return Optional.of(new Result(run.getRunNo(), run.getStatus().name()));
        } catch (BusinessException e) {
            if (e.code() == ErrorCode.MRP_RUNNING) {
                // 수동 실행과 겹쳤다. 시계 쪽은 건너뛰고 시계 응답은 정상으로 준다.
                log.info("MRP가 이미 실행 중이라 시계 트리거(기준 시각 {})를 건너뜁니다", baseAt);
                return Optional.empty();
            }
            throw e;
        }
    }
}
