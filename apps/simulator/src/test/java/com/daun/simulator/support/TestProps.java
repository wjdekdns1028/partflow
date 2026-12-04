package com.daun.simulator.support;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.daun.simulator.config.MeasureProperties;
import com.daun.simulator.config.SimProperties;

/** 단위 테스트용 설정. 값은 simulator.yml의 기본값과 같다. */
public final class TestProps {

    public static final LocalDateTime START = LocalDateTime.parse("2026-12-01T06:00:00");

    private TestProps() {
    }

    /** 효과 측정 설정의 기본값(simulator.yml과 같다). */
    public static MeasureProperties measure() {
        return measure(MeasureProperties.Mode.PARTFLOW, 1.1);
    }

    public static MeasureProperties measure(MeasureProperties.Mode mode, double orderFactor) {
        Map<String, Long> prices = new LinkedHashMap<>();
        prices.put("P-FRM", 150_000L);
        prices.put("P-FAB", 80_000L);
        prices.put("P-LEA", 250_000L);
        prices.put("P-PNL", 120_000L);
        prices.put("P-MTR", 60_000L);
        prices.put("P-TIR", 150_000L);
        prices.put("P-BLT", 200L);
        return new MeasureProperties(mode, null, new MeasureProperties.Baseline(orderFactor, "V-DA1", 10.5, 3.5, 72),
                new MeasureProperties.Economics(32_000_000L, 39_000_000L, 4_500_000L, 6_000_000L, 3_000_000L, 0.20,
                        800_000L, 1_200_000L, prices),
                new MeasureProperties.Report(null, null));
    }

    public static SimProperties defaults() {
        return with("1", null);
    }

    public static SimProperties with(String speed, LocalDateTime stopAt) {
        Map<String, SimProperties.Supplier> suppliers = new LinkedHashMap<>();
        suppliers.put("SUP-01", new SimProperties.Supplier("대한시트", 6, 0.10, 6, 12, 0.01, 4));
        suppliers.put("SUP-02", new SimProperties.Supplier("한빛트림", 5, 0.10, 6, 12, 0.01, 3));
        suppliers.put("SUP-03", new SimProperties.Supplier("성진프레스", 8, 0.15, 6, 12, 0.02, 5));
        suppliers.put("SUP-04", new SimProperties.Supplier("동아전장", 9, 0.40, 8, 16, 0.03, 5));
        suppliers.put("SUP-05", new SimProperties.Supplier("세진타이어", 4, 0.10, 6, 12, 0.005, 4));
        suppliers.put("SUP-06", new SimProperties.Supplier("우진볼트", 2, 0.05, 4, 8, 0.005, 2));
        return new SimProperties(42L, speed, START, stopAt, false, false, List.of("http://localhost:5173"),
                new SimProperties.Partflow("http://localhost:8080", 30000), new SimProperties.Retry(3, 0),
                new SimProperties.Dealer("DA1-STD", 9, 12, "DA1-PRM", 3, 5), new SimProperties.Line(6, 22, 60, 15),
                new SimProperties.Claim(72, 720, 0.002, 0.15), new SimProperties.Quality(24),
                new SimProperties.Events(12, 0.05, 24, 0.05, 6, 0.03), suppliers);
    }

    /** 난수가 끼지 않는 협력사: 지연 확률 0, 불합격률 0. 준비·운송 시간은 그대로다. */
    public static SimProperties calm(String speed) {
        SimProperties base = with(speed, null);
        Map<String, SimProperties.Supplier> suppliers = new LinkedHashMap<>();
        base.suppliers().forEach((code, s) -> suppliers.put(code, new SimProperties.Supplier(s.name(), s.prepHours(),
                0.0, s.delayMinHours(), s.delayMaxHours(), 0.0, s.transitHours())));
        return withSuppliers(base, suppliers);
    }

    public static SimProperties withSupplier(SimProperties base, String code, SimProperties.Supplier supplier) {
        Map<String, SimProperties.Supplier> suppliers = new LinkedHashMap<>(base.suppliers());
        suppliers.put(code, supplier);
        return withSuppliers(base, suppliers);
    }

    public static SimProperties withSuppliers(SimProperties b, Map<String, SimProperties.Supplier> suppliers) {
        return new SimProperties(b.randomSeed(), b.speed(), b.startTime(), b.stopAt(), b.resetOnStart(),
                b.loopEnabled(), b.allowedOrigins(), b.partflow(), b.retry(), b.dealer(), b.line(), b.claim(),
                b.quality(), b.events(), suppliers);
    }

    public static SimProperties withEvents(SimProperties b, SimProperties.Events events) {
        return new SimProperties(b.randomSeed(), b.speed(), b.startTime(), b.stopAt(), b.resetOnStart(),
                b.loopEnabled(), b.allowedOrigins(), b.partflow(), b.retry(), b.dealer(), b.line(), b.claim(),
                b.quality(), events, b.suppliers());
    }

    public static SimProperties withClaim(SimProperties b, SimProperties.Claim claim) {
        return new SimProperties(b.randomSeed(), b.speed(), b.startTime(), b.stopAt(), b.resetOnStart(),
                b.loopEnabled(), b.allowedOrigins(), b.partflow(), b.retry(), b.dealer(), b.line(), claim,
                b.quality(), b.events(), b.suppliers());
    }
}
