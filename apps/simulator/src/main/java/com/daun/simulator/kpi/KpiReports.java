package com.daun.simulator.kpi;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.daun.simulator.config.MeasureProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 리포트 파일 쓰기와 읽기(FR-KPI-10, 10a, 10b). */
@Component
public class KpiReports {

    /** 시뮬레이터에 동봉한 기준 리포트의 위치(클래스패스). */
    static final String BUNDLED = "baseline/BASELINE-%d.json";

    private final MeasureProperties measure;
    private final ObjectMapper objectMapper;

    public KpiReports(MeasureProperties measure, ObjectMapper objectMapper) {
        this.measure = measure;
        this.objectMapper = objectMapper;
    }

    /** sim.report.dir이 비어 있으면 저장하지 않고 null을 돌려준다. */
    public Path write(KpiReport report) {
        Path dir = dir();
        if (dir == null) {
            return null;
        }
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve("%s-%d.json".formatted(report.label(), report.seed()));
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), report);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 같은 시드의 기준 리포트(배수 1.1). sim.report.dir에서 먼저 찾고, 없으면 동봉한 것을 쓴다.
     * 어디에도 없으면 null.
     */
    public KpiReport findBaseline(long seed) {
        try {
            Path dir = dir();
            if (dir != null) {
                Path file = dir.resolve("BASELINE-%d.json".formatted(seed));
                if (Files.isRegularFile(file)) {
                    return objectMapper.readValue(file.toFile(), KpiReport.class);
                }
            }
            ClassPathResource bundled = new ClassPathResource(BUNDLED.formatted(seed));
            if (!bundled.exists()) {
                return null;
            }
            try (InputStream in = bundled.getInputStream()) {
                return objectMapper.readValue(in, KpiReport.class);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path dir() {
        String dir = measure.report() == null ? null : measure.report().dir();
        return dir == null || dir.isBlank() ? null : Path.of(dir);
    }
}
