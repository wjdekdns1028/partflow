package com.daun.simulator.api;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.daun.simulator.config.MeasureProperties;
import com.daun.simulator.config.MeasureProperties.Mode;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.kpi.KpiPoint;
import com.daun.simulator.kpi.KpiReport;
import com.daun.simulator.kpi.KpiReports;

/** 효과 측정 결과 조회(FR-KPI-10, 10a). 차이와 어느 쪽이 유리한지는 여기서 계산한다(3D는 표시만 한다). */
@RestController
public class ReportController {

    /** GET /sim/report: 현재 실행의 누적 KPI. */
    public record Current(String mode, String label, Double orderFactor, long seed, LocalDateTime simTime,
            KpiPoint kpi) {
    }

    /** 비교의 한 줄. diff = partflow − baseline, better는 PARTFLOW·BASELINE·SAME. */
    public record Diff(String metric, double baseline, double partflow, double diff, String better) {
    }

    public record BaselineSide(String generatedAt, String commit, Double orderFactor, KpiPoint kpi) {
    }

    public record PartflowSide(KpiPoint kpi) {
    }

    /** GET /sim/report/compare. */
    public record Comparison(LocalDateTime at, long seed, BaselineSide baseline, PartflowSide partflow,
            List<Diff> diff) {
    }

    private final SimEngine engine;
    private final SimProperties properties;
    private final MeasureProperties measure;
    private final KpiReports reports;

    public ReportController(SimEngine engine, SimProperties properties, MeasureProperties measure,
            KpiReports reports) {
        this.engine = engine;
        this.properties = properties;
        this.measure = measure;
        this.reports = reports;
    }

    @GetMapping("/sim/report")
    public Current report(@RequestParam(required = false) String mode) {
        if (mode != null && !measure.mode().name().equals(mode)) {
            throw new SimApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                    "지금은 %s 모드로 실행 중입니다".formatted(measure.mode()));
        }
        return engine.read(e -> new Current(measure.mode().name(), measure.label(),
                measure.mode() == Mode.BASELINE ? measure.baseline().orderFactor() : null, properties.randomSeed(),
                e.now(), e.world().kpi().current(e.now())));
    }

    @GetMapping("/sim/report/compare")
    public Comparison compare(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime at) {
        if (measure.mode() != Mode.PARTFLOW) {
            throw new SimApiException(HttpStatus.CONFLICT, "NOT_PARTFLOW_MODE",
                    "비교는 PARTFLOW 모드로 실행 중일 때만 할 수 있습니다");
        }
        LocalDateTime hour = at.truncatedTo(ChronoUnit.HOURS);
        KpiReport baseline = reports.findBaseline(properties.randomSeed());
        if (baseline == null) {
            throw new SimApiException(HttpStatus.NOT_FOUND, "BASELINE_REPORT_NOT_FOUND",
                    "시드 %d의 기준 리포트가 없습니다. compare 태스크로 먼저 만드세요".formatted(properties.randomSeed()));
        }
        if (hour.isAfter(baseline.endTime())) {
            throw new SimApiException(HttpStatus.CONFLICT, "REPORT_RANGE_EXCEEDED",
                    "기준 리포트는 %s까지입니다".formatted(baseline.endTime()));
        }
        KpiPoint base = pointAt(baseline.series(), hour);
        KpiPoint mine = engine.read(e -> pointAt(e.world().kpi().series(), hour));
        if (base == null || mine == null) {
            throw new IllegalArgumentException("그 가상 시각(%s)의 기록이 아직 없습니다".formatted(hour));
        }
        return new Comparison(hour, properties.randomSeed(),
                new BaselineSide(baseline.generatedAt(), baseline.commit(), baseline.orderFactor(), base),
                new PartflowSide(mine), diffs(base, mine));
    }

    private static KpiPoint pointAt(List<KpiPoint> series, LocalDateTime hour) {
        return series.stream().filter(p -> p.simTime().equals(hour)).findFirst().orElse(null);
    }

    /** 매출과 이익 기여는 클수록, 정지 시간·재고 금액·리콜 대상은 작을수록 유리하다. */
    static List<Diff> diffs(KpiPoint base, KpiPoint mine) {
        return List.of(
                diff("revenue", base.revenue(), mine.revenue(), true),
                diff("lineStopHours", base.lineStopHours(), mine.lineStopHours(), false),
                diff("avgInventoryValue", base.avgInventoryValue(), mine.avgInventoryValue(), false),
                diff("recallCount", base.recallVehicles(), mine.recallVehicles(), false),
                diff("profit", base.profit(), mine.profit(), true));
    }

    static Diff diff(String metric, double baseline, double partflow, boolean higherIsBetter) {
        double diff = partflow - baseline;
        String better = diff == 0 ? "SAME" : (diff > 0) == higherIsBetter ? "PARTFLOW" : "BASELINE";
        return new Diff(metric, baseline, partflow, diff, better);
    }
}
