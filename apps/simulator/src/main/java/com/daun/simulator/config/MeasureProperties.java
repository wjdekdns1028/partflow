package com.daun.simulator.config;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 효과 측정 설정(요구사항 10장). sim.* 가운데 모드, 기준 방식, 가상 경제 값, 리포트만 따로 묶었다.
 * 기본값은 simulator.yml에 있다.
 *
 * @param days 주면 시작 시각 + 이 날수에서 멈춘다(헤드리스 실행, FR-KPI-04). sim.stop-at이 있으면 그쪽이 먼저다
 */
@ConfigurationProperties("sim")
public record MeasureProperties(Mode mode, Integer days, Baseline baseline, Economics economics, Report report) {

    public enum Mode {
        /** 부품다있소가 MRP로 발주한다. */
        PARTFLOW,
        /** 부품다있소 없이 담당자가 주 1회 고정 발주한다(10.1). */
        BASELINE
    }

    /**
     * 기준 방식(BASELINE)의 발주 가정.
     *
     * @param orderFactor       정기 발주량 = 지난주 사용량 × 이 배수
     * @param rootItem          완성차 품목 코드(대당 소요량을 BOM 정전개로 구할 때 쓴다)
     * @param firstDailyStd     첫 발주가 가정하는 하루 생산 대수(STD)
     * @param firstDailyPrm     첫 발주가 가정하는 하루 생산 대수(PRM)
     * @param needByHours       정기 발주의 needBy = 발주 시각 + 이 시간
     */
    public record Baseline(double orderFactor, String rootItem, double firstDailyStd, double firstDailyPrm,
            int needByHours) {
    }

    /** 가상 경제 값(10.3). 금액은 원 단위다. */
    public record Economics(long stdPrice, long prmPrice, long stdContribution, long prmContribution,
            long lineStopLossPerHour, double holdingRate, long urgentOrderCost, long recallCostPerVehicle,
            Map<String, Long> unitPrices) {
    }

    /**
     * 리포트(FR-KPI-10).
     *
     * @param dir    저장할 폴더. 비어 있으면 저장하지 않는다
     * @param commit 리포트에 적을 커밋 번호(실행하는 쪽이 넘겨준다)
     */
    public record Report(String dir, String commit) {
    }

    /** 리포트 이름: PARTFLOW, BASELINE(배수 1.1), BASELINE-1.3처럼 배수가 기본값이 아니면 뒤에 붙인다. */
    public String label() {
        if (mode == Mode.PARTFLOW) {
            return "PARTFLOW";
        }
        return Math.abs(baseline.orderFactor() - DEFAULT_ORDER_FACTOR) < 1e-9 ? "BASELINE"
                : "BASELINE-" + baseline.orderFactor();
    }

    public static final double DEFAULT_ORDER_FACTOR = 1.1;
}
