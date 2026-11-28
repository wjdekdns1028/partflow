package com.daun.partflow.clock.application;

import com.daun.partflow.clock.domain.ClockTickedEvent;
import com.daun.partflow.clock.domain.MrpBoundary;
import com.daun.partflow.clock.infra.ClockRepository;
import com.daun.partflow.clock.infra.ClockRepository.ClockState;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import java.time.LocalDateTime;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 시계 갱신(FR-CLK-01·02). MRP 실행은 여기서 하지 않고, 경계를 넘었는지만 알려준다. */
@Service
public class ClockService {

    private final ClockRepository clockRepository;
    private final ApplicationEventPublisher events;

    public ClockService(ClockRepository clockRepository, ApplicationEventPublisher events) {
        this.clockRepository = clockRepository;
        this.events = events;
    }

    /** @return 이번 호출로 MRP 경계(00·06·12·18시)를 넘었는지 */
    @Transactional
    public boolean tick(LocalDateTime simTime, int speed) {
        ClockState state = clockRepository.lockForUpdate();
        if (simTime.isBefore(state.simTime())) {
            throw new BusinessException(ErrorCode.CLOCK_BACKWARD,
                    "현재 업무 시각 " + state.simTime() + "보다 이른 시각입니다: " + simTime);
        }
        clockRepository.tick(simTime, speed);
        events.publishEvent(new ClockTickedEvent(simTime, speed));
        // 경계는 업무 시계(sim_time)가 아니라 직전 clock 호출 시각과 비교한다.
        // X-Sim-Time 헤더가 sim_time을 먼저 전진시켜도 트리거를 놓치지 않기 위해서다.
        return MrpBoundary.crossed(state.lastClockAt(), simTime);
    }
}
