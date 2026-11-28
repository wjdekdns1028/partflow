package com.daun.partflow.clock.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 업무 시각(가상 시각). 모든 업무 날짜는 이 값을 쓴다. */
public interface BusinessClock {

    LocalDateTime now();

    default LocalDate today() {
        return now().toLocalDate();
    }

    /** 주어진 시각이 현재보다 늦을 때만 시계를 전진시킨다. 이르거나 같으면 아무것도 하지 않는다. */
    void advanceTo(LocalDateTime simTime);
}
