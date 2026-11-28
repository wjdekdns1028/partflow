package com.daun.partflow.clock.domain;

import java.time.LocalDateTime;

/**
 * MRP 실행 경계(매일 00·06·12·18시) 판정(FR-CLK-03).
 * "직전 clock 호출 시각 < 경계 ≤ 이번 호출 시각"인 경계가 하나라도 있으면 넘은 것이다.
 */
public final class MrpBoundary {

    public static final int INTERVAL_HOURS = 6;

    private MrpBoundary() {
    }

    public static boolean crossed(LocalDateTime previous, LocalDateTime current) {
        if (previous == null || !current.isAfter(previous)) {
            return false;
        }
        return !nextBoundaryAfter(previous).isAfter(current);
    }

    /** previous보다 뒤에 오는 가장 가까운 경계. previous가 경계 위에 있으면 다음 경계다. */
    static LocalDateTime nextBoundaryAfter(LocalDateTime previous) {
        LocalDateTime slotStart = previous.toLocalDate().atStartOfDay()
                .plusHours((long) (previous.getHour() / INTERVAL_HOURS) * INTERVAL_HOURS);
        return slotStart.plusHours(INTERVAL_HOURS);
    }
}
