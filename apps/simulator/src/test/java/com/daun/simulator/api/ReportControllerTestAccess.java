package com.daun.simulator.api;

/** ReportController의 패키지 안쪽 계산을 다른 패키지의 테스트가 부를 수 있게 한다. */
public final class ReportControllerTestAccess {

    private ReportControllerTestAccess() {
    }

    public static String better(String metric, double baseline, double partflow, boolean higherIsBetter) {
        return ReportController.diff(metric, baseline, partflow, higherIsBetter).better();
    }
}
