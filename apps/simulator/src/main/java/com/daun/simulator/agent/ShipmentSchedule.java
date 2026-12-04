package com.daun.simulator.agent;

import java.time.LocalDateTime;
import java.util.Random;

import com.daun.simulator.config.SimProperties;

/** 협력사 출하 시각과 검사 불합격 수량 계산(FR-SIM-11, FR-SIM-12). */
public final class ShipmentSchedule {

    private ShipmentSchedule() {
    }

    /** 이번 출하의 지연 시간. 지연 확률에 걸리지 않으면 0, 걸리면 지연 범위 안의 정수 시간(균등). */
    public static int delayHours(Random random, SimProperties.Supplier profile) {
        if (random.nextDouble() >= profile.delayRate()) {
            return 0;
        }
        return profile.delayMinHours() + random.nextInt(profile.delayMaxHours() - profile.delayMinHours() + 1);
    }

    /** 출하 시각 = ACK + 준비 시간 + 지연 시간. */
    public static LocalDateTime shipAt(LocalDateTime ackAt, int prepHours, int delayHours) {
        return ackAt.plusHours(prepHours).plusHours(delayHours);
    }

    /** 긴급 발주의 준비 시간: 절반(올림). */
    public static int urgentPrepHours(int prepHours) {
        return (prepHours + 1) / 2;
    }

    /** 보충 납품의 출하 시각 = 잔량을 발견한 시각 + 준비 시간의 절반. */
    public static LocalDateTime refillAt(LocalDateTime foundAt, int prepHours) {
        return foundAt.plusMinutes(prepHours * 30L);
    }

    /** 공급 중단 중이면 중단이 끝나는 시각으로 미룬다. haltedUntil이 null이면 중단 중이 아니다. */
    public static LocalDateTime afterHalt(LocalDateTime shipAt, LocalDateTime haltedUntil) {
        return haltedUntil != null && shipAt.isBefore(haltedUntil) ? haltedUntil : shipAt;
    }

    /** 수량 하나하나를 불합격률로 굴려 불합격 수량을 정한다. */
    public static int failQty(Random random, int qty, double rejectRate) {
        int failed = 0;
        for (int i = 0; i < qty; i++) {
            if (random.nextDouble() < rejectRate) {
                failed++;
            }
        }
        return failed;
    }
}
