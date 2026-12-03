package com.daun.simulator.support;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.daun.simulator.config.SimProperties;

/** 단위 테스트용 설정. 값은 simulator.yml의 기본값과 같다. */
public final class TestProps {

    public static final LocalDateTime START = LocalDateTime.parse("2026-12-01T06:00:00");

    private TestProps() {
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
}
