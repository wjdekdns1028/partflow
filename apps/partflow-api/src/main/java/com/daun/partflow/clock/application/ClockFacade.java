package com.daun.partflow.clock.application;

import com.daun.partflow.clock.domain.MrpTrigger;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 시계 갱신과 MRP 트리거를 잇는다(FR-CLK-03).
 * 시계 갱신 트랜잭션을 커밋한 뒤, 트랜잭션 밖에서 MRP를 동기로 돌린다.
 */
@Component
public class ClockFacade {

    private final ClockService clockService;
    private final ObjectProvider<MrpTrigger> mrpTrigger;

    public ClockFacade(ClockService clockService, ObjectProvider<MrpTrigger> mrpTrigger) {
        this.clockService = clockService;
        this.mrpTrigger = mrpTrigger;
    }

    public Optional<MrpTrigger.Result> tick(LocalDateTime simTime, int speed) {
        boolean crossedBoundary = clockService.tick(simTime, speed);
        if (!crossedBoundary) {
            return Optional.empty();
        }
        MrpTrigger trigger = mrpTrigger.getIfAvailable();
        return trigger == null ? Optional.empty() : trigger.runAt(simTime);
    }
}
