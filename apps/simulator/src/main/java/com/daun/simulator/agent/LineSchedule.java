package com.daun.simulator.agent;

import java.time.LocalDateTime;

import com.daun.simulator.config.SimProperties;

/** 생산 라인의 시도 시각(FR-SIM-13). 가동 시간은 startHour 이상 endHour 미만이다. */
public final class LineSchedule {

    private LineSchedule() {
    }

    /** at 이후(at 포함) 가동 시간 안의 첫 시각. */
    public static LocalDateTime firstAt(LocalDateTime at, SimProperties.Line line) {
        throw new UnsupportedOperationException("구현 전");
    }

    /** at에서 minutes분 뒤의 시도 시각. 가동 시간을 넘기면 다음 날 가동 시작 시각이다. */
    public static LocalDateTime nextAt(LocalDateTime at, int minutes, SimProperties.Line line) {
        throw new UnsupportedOperationException("구현 전");
    }
}
