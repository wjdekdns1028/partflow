package com.daun.mockerp;

/**
 * 장애 주입 설정.
 *
 * @param failRate  실패 비율(0.0~1.0). 0이면 장애 없음
 * @param mode      장애 모드
 * @param latencyMs TIMEOUT 모드에서 응답을 늦추는 시간(0~5000ms)
 * @param seed      같은 시드면 같은 전표가 같은 시도에서 실패한다
 */
public record FaultSettings(double failRate, FaultMode mode, int latencyMs, long seed) {

    public static FaultSettings none() {
        return new FaultSettings(0.0, FaultMode.ERROR_500, 0, 0L);
    }

    public void validate() {
        if (failRate < 0.0 || failRate > 1.0) {
            throw new IllegalArgumentException("failRate는 0.0~1.0이어야 합니다");
        }
        if (mode == null) {
            throw new IllegalArgumentException("mode는 ERROR_500 또는 TIMEOUT이어야 합니다");
        }
        if (latencyMs < 0 || latencyMs > 5000) {
            throw new IllegalArgumentException("latencyMs는 0~5000이어야 합니다");
        }
    }
}
