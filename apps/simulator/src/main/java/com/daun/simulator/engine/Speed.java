package com.daun.simulator.engine;

/** 배속. 0은 정지, MAX는 대기 없이 스텝을 반복한다. 스텝 사이 실제 간격은 1초 ÷ 배속이다(FR-SIM-01). */
public record Speed(int value, boolean max) {

    public static final Speed PAUSED = new Speed(0, false);
    public static final Speed MAX = new Speed(20, true);

    /** "0", "1", "5", "20", "MAX"만 받는다. */
    public static Speed parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("배속이 없습니다");
        }
        return switch (text.trim().toUpperCase()) {
            case "0" -> PAUSED;
            case "1" -> new Speed(1, false);
            case "5" -> new Speed(5, false);
            case "20" -> new Speed(20, false);
            case "MAX" -> MAX;
            default -> throw new IllegalArgumentException("배속은 0, 1, 5, 20, MAX 중 하나여야 합니다: " + text);
        };
    }

    public boolean paused() {
        return value == 0;
    }

    /** 스텝 사이에 쉬는 실제 시간(ms). */
    public long stepDelayMillis() {
        return max || paused() ? 0 : 1000L / value;
    }

    /** 부품다있소 시계에 알리는 배속 숫자. MAX는 화면용 숫자가 없어 20으로 알린다. */
    public int clockValue() {
        return value;
    }

    public String label() {
        return max ? "MAX" : String.valueOf(value);
    }
}
