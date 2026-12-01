package com.daun.partflow.production.application;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.production.domain.ProductionEvents.LineResumed;
import com.daun.partflow.production.domain.ProductionEvents.LineStopped;
import com.daun.partflow.production.domain.ProductionEvents.Missing;
import com.daun.partflow.production.infra.LineStatusRepository;
import com.daun.partflow.production.infra.LineStatusRepository.LineState;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 라인 상태(RUNNING·STOPPED). 정지와 재개 이벤트는 상태가 실제로 바뀐 요청만 낸다. */
@Service
public class LineService {

    private final LineStatusRepository lineStatusRepository;
    private final BusinessClock businessClock;
    private final ApplicationEventPublisher events;

    public LineService(LineStatusRepository lineStatusRepository, BusinessClock businessClock,
            ApplicationEventPublisher events) {
        this.lineStatusRepository = lineStatusRepository;
        this.businessClock = businessClock;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public LineState current() {
        return lineStatusRepository.current();
    }

    /**
     * 부품 부족으로 라인을 세운다. 생산 트랜잭션은 이미 롤백됐으므로 별도 트랜잭션으로 기록한다(FR-PRD-03).
     * 이미 정지 상태면 아무것도 하지 않아, LINE_STOPPED는 한 번만 나간다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void stop(List<Missing> missing) {
        String reason = "부품 부족: " + String.join(", ", missing.stream().map(Missing::itemCode).toList());
        if (lineStatusRepository.stopIfRunning(reason, businessClock.now())) {
            events.publishEvent(new LineStopped(reason, missing));
        }
    }

    /** 생산에 성공했을 때 부른다(생산과 같은 트랜잭션). 정지 상태였을 때만 재개하고 이벤트를 낸다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void resumeIfStopped() {
        if (lineStatusRepository.resumeIfStopped(businessClock.now())) {
            events.publishEvent(new LineResumed());
        }
    }
}
