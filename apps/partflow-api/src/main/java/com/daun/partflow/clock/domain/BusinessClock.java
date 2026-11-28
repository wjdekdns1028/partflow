package com.daun.partflow.clock.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 업무 시각(가상 시각). 모든 업무 날짜는 이 값을 쓴다. M1은 읽기만, 갱신은 M2에서 붙인다. */
public interface BusinessClock {

    LocalDateTime now();

    default LocalDate today() {
        return now().toLocalDate();
    }
}
