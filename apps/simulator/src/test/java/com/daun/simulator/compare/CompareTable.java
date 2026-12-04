package com.daun.simulator.compare;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;

import com.daun.simulator.kpi.KpiPoint;

/** 비교 실행의 결과를 표(Markdown)로 만든다(FR-KPI-11). 값은 시드들의 평균(최소~최대)이다. */
public final class CompareTable {

    /** 표의 한 줄. unit: 원이면 억 원으로, 그 밖에는 그대로 적는다. */
    record Metric(String name, String unit, ToDoubleFunction<KpiPoint> value, Boolean higherIsBetter) {
    }

    static final List<Metric> METRICS = List.of(
            new Metric("매출", "억 원", p -> p.revenue() / 1e8, true),
            new Metric("이익 기여", "억 원", p -> p.profit() / 1e8, true),
            new Metric("생산 대수", "대", KpiPoint::produced, true),
            new Metric("라인 정지 시간", "시간", KpiPoint::lineStopHours, false),
            new Metric("납기 준수율", "%", p -> p.onTimeRate() == null ? Double.NaN : p.onTimeRate() * 100, true),
            new Metric("평균 재고 금액", "억 원", p -> p.avgInventoryValue() / 1e8, false),
            new Metric("긴급 발주 횟수", "회", KpiPoint::urgentOrders, false),
            new Metric("리콜 대상 대수", "대", KpiPoint::recallVehicles, false),
            new Metric("품질 이슈 건수", "건", KpiPoint::recallIssues, null),
            new Metric("(참고) 못 만든 대수", "대", KpiPoint::lostVehicles, false),
            new Metric("(내역) 공헌이익 합", "억 원", p -> p.contribution() / 1e8, true),
            new Metric("(내역) 고정비 손실", "억 원", p -> p.fixedLoss() / 1e8, false),
            new Metric("(내역) 재고 유지비", "억 원", p -> p.holdingCost() / 1e8, false),
            new Metric("(내역) 긴급 비용", "억 원", p -> p.urgentCost() / 1e8, false),
            new Metric("(내역) 리콜 비용", "억 원", p -> p.recallCost() / 1e8, false));

    private CompareTable() {
    }

    /** 평균, 최소, 최대. 값이 없는(NaN) 실행은 뺀다. */
    record Stat(double mean, double min, double max, int count) {

        static Stat of(List<Double> values) {
            List<Double> valid = values.stream().filter(v -> !v.isNaN()).toList();
            if (valid.isEmpty()) {
                return new Stat(Double.NaN, Double.NaN, Double.NaN, 0);
            }
            return new Stat(valid.stream().mapToDouble(Double::doubleValue).average().orElseThrow(),
                    valid.stream().mapToDouble(Double::doubleValue).min().orElseThrow(),
                    valid.stream().mapToDouble(Double::doubleValue).max().orElseThrow(), valid.size());
        }

        String text() {
            return count == 0 ? "-" : "%s (%s~%s)".formatted(number(mean), number(min), number(max));
        }
    }

    static String number(double value) {
        return String.format(Locale.ROOT, "%,.2f", value);
    }

    static Stat stat(List<SimRun> runs, String label, Metric metric) {
        return Stat.of(runs.stream().filter(r -> r.label().equals(label))
                .map(r -> metric.value().applyAsDouble(r.report().finalKpi())).toList());
    }

    /**
     * 조건별 평균(최소~최대)과, PARTFLOW 평균에서 기준(BASELINE 1.1) 평균을 뺀 차이.
     * 유리한 쪽은 평균으로 정한다. 방향이 없는 지표(품질 이슈 건수)는 적지 않는다.
     */
    public static String render(List<SimRun> runs, List<String> labels, String baseLabel, String partflowLabel) {
        StringBuilder out = new StringBuilder();
        out.append("| KPI | 단위 |");
        labels.forEach(l -> out.append(' ').append(l).append(" |"));
        out.append(" 차이(").append(partflowLabel).append(" − ").append(baseLabel).append(") | 평균이 유리한 쪽 |\n");
        out.append("|---|---|").append("---:|".repeat(labels.size())).append("---:|---|\n");
        for (Metric metric : METRICS) {
            out.append("| ").append(metric.name()).append(" | ").append(metric.unit()).append(" |");
            for (String label : labels) {
                out.append(' ').append(stat(runs, label, metric).text()).append(" |");
            }
            Stat base = stat(runs, baseLabel, metric);
            Stat mine = stat(runs, partflowLabel, metric);
            if (base.count() == 0 || mine.count() == 0) {
                out.append(" - | - |\n");
                continue;
            }
            double diff = mine.mean() - base.mean();
            out.append(' ').append(diff > 0 ? "+" : "").append(number(diff)).append(" | ")
                    .append(better(diff, metric.higherIsBetter(), baseLabel, partflowLabel)).append(" |\n");
        }
        return out.toString();
    }

    static String better(double diff, Boolean higherIsBetter, String baseLabel, String partflowLabel) {
        if (higherIsBetter == null) {
            return "-";
        }
        if (Math.abs(diff) < 0.005) {
            return "같음";
        }
        return (diff > 0) == higherIsBetter ? partflowLabel : baseLabel;
    }

    /** 시드별 값(부록). */
    public static String perSeed(List<SimRun> runs, List<String> labels) {
        StringBuilder out = new StringBuilder();
        out.append("| 조건 | 시드 | 생산 | 매출(억) | 이익 기여(억) | 정지(h) | 납기 준수율(%) | 평균 재고(억) | 긴급 발주 | ")
                .append("리콜 대상 | 이슈 | 에러 | 실제(초) |\n|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        List<SimRun> sorted = new ArrayList<>(runs);
        sorted.sort((a, b) -> a.label().equals(b.label()) ? Long.compare(a.seed(), b.seed())
                : Integer.compare(labels.indexOf(a.label()), labels.indexOf(b.label())));
        for (SimRun run : sorted) {
            KpiPoint p = run.report().finalKpi();
            out.append("| %s | %d | %d | %s | %s | %s | %s | %s | %d | %d | %d | %d | %s |\n".formatted(run.label(),
                    run.seed(), p.produced(), number(p.revenue() / 1e8), number(p.profit() / 1e8),
                    number(p.lineStopHours()), p.onTimeRate() == null ? "-" : number(p.onTimeRate() * 100),
                    number(p.avgInventoryValue() / 1e8), p.urgentOrders(), p.recallVehicles(), p.recallIssues(),
                    run.errors(), number(run.realSeconds())));
        }
        return out.toString();
    }
}
