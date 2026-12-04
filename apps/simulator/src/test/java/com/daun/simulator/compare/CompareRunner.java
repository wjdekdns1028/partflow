package com.daun.simulator.compare;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.daun.simulator.compare.SimRun.Case;
import com.daun.simulator.e2e.PartflowServer;

/**
 * 비교 실행(FR-KPI-11): 시드마다 BASELINE(배수 1.1, 1.3)과 PARTFLOW를 같은 조건으로 돌리고 reports/compare.md를
 * 만든다. 부품다있소와 테스트용 MySQL을 같은 JVM에 띄우므로 Docker가 필요하다. 로컬에서만 돌린다(CI 아님).
 *
 * <pre>./gradlew compare -Pseeds=42-51 -Pdays=30</pre>
 *
 * 인자: --seeds=42-51(또는 42,43) --days=30 --out=reports --commit=abc1234 --bundle=동봉할 폴더
 */
public final class CompareRunner {

    private CompareRunner() {
    }

    public static void main(String[] args) throws IOException {
        Locale.setDefault(Locale.ROOT);
        List<Long> seeds = seeds(arg(args, "seeds", "42-51"));
        int days = Integer.parseInt(arg(args, "days", "30"));
        Path out = Path.of(arg(args, "out", "reports"));
        String commit = arg(args, "commit", "");
        String bundle = arg(args, "bundle", "");
        long started = System.nanoTime();
        List<SimRun> runs = new ArrayList<>();

        // 기준 방식은 시계가 MRP를 부르지 않는 부품다있소에서, PARTFLOW는 MRP가 켜진 부품다있소에서 돌린다.
        PartflowServer baseline = PartflowServer.start(false, true);
        try {
            for (Case c : List.of(Case.BASELINE_11, Case.BASELINE_13)) {
                for (long seed : seeds) {
                    runs.add(log(SimRun.run(baseline.baseUrl(), c, seed, days, out.toString(), commit, true)));
                }
            }
        } finally {
            baseline.close();
        }
        PartflowServer partflow = PartflowServer.start(true, true);
        try {
            for (long seed : seeds) {
                runs.add(log(SimRun.run(partflow.baseUrl(), Case.PARTFLOW, seed, days, out.toString(), commit, true)));
            }
        } finally {
            partflow.close();
        }
        double totalSeconds = (System.nanoTime() - started) / 1_000_000_000.0;

        List<String> labels = List.of(Case.BASELINE_11.label(), Case.BASELINE_13.label(), Case.PARTFLOW.label());
        long errors = runs.stream().mapToLong(SimRun::errors).sum();
        long unfinished = runs.stream().filter(r -> r.stoppedReason() == null || !r.stoppedReason().contains("stop-at"))
                .count();
        String text = """
                # 효과 비교 (가상 시뮬레이션 기준)

                - 시드 %s (%d개), 가상 %d일, 조건 %d가지 → 실행 %d회
                - 생성일 %s, 커밋 %s
                - 전체 실행 시간(실제): %s초 (%s분). 부품다있소·MySQL 기동 시간 포함
                - 에러 합계 %d건, 끝까지 가지 못한 실행 %d회
                - 값은 시드들의 평균(최소~최대). 실제 기업의 성과가 아니다.

                기준 방식(BASELINE)의 가정: 담당자가 주 1회(월요일 06:00) 발주, 발주량 = 지난주 사용량 × 배수(1.1 또는 1.3),
                라인이 부품 부족으로 멈추면 긴급 발주, LOT 기록 없음(리콜 대상 = LOT 입고부터 이슈 등록까지 그 품목을 쓴 모든 차).

                %s
                ## 시드별

                %s""".formatted(arg(args, "seeds", "42-51"), seeds.size(), days, labels.size(), runs.size(),
                LocalDate.now(), commit.isBlank() ? "-" : commit, CompareTable.number(totalSeconds),
                CompareTable.number(totalSeconds / 60), errors, unfinished,
                CompareTable.render(runs, labels, Case.BASELINE_11.label(), Case.PARTFLOW.label()),
                CompareTable.perSeed(runs, labels));
        Files.createDirectories(out);
        Path file = out.resolve("compare.md");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        System.out.println(text);
        System.out.println("저장: " + file.toAbsolutePath());

        if (!bundle.isBlank()) {
            // 기본 시드의 기준 리포트를 시뮬레이터에 동봉한다(FR-KPI-10b)
            Path source = out.resolve("BASELINE-42.json");
            if (Files.isRegularFile(source)) {
                Files.createDirectories(Path.of(bundle));
                // 사람이 읽을 파일이 아니라 줄바꿈 없이 넣는다(크기가 절반쯤 된다)
                com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                mapper.writeValue(Path.of(bundle).resolve("BASELINE-42.json").toFile(), mapper.readTree(source.toFile()));
                System.out.println("동봉: " + Path.of(bundle).resolve("BASELINE-42.json").toAbsolutePath());
            }
        }
        // 부품다있소의 백그라운드 스레드가 남아 있어도 끝낸다
        System.exit(errors == 0 && unfinished == 0 ? 0 : 1);
    }

    private static SimRun log(SimRun run) {
        System.out.printf("%-13s seed=%d 생산 %d대, 이익 기여 %s억, 정지 %sh, 에러 %d, %s초 (%s)%n", run.label(),
                run.seed(), run.report().finalKpi().produced(),
                CompareTable.number(run.report().finalKpi().profit() / 1e8),
                CompareTable.number(run.report().finalKpi().lineStopHours()), run.errors(),
                CompareTable.number(run.realSeconds()), run.stoppedReason());
        return run;
    }

    static String arg(String[] args, String name, String fallback) {
        String prefix = "--" + name + "=";
        for (String arg : args) {
            if (arg.startsWith(prefix)) {
                return arg.substring(prefix.length());
            }
        }
        return fallback;
    }

    /** "42-51" 또는 "42,43,50". */
    static List<Long> seeds(String text) {
        List<Long> seeds = new ArrayList<>();
        for (String part : text.split(",")) {
            String[] range = part.trim().split("-");
            long from = Long.parseLong(range[0].trim());
            long to = range.length > 1 ? Long.parseLong(range[1].trim()) : from;
            for (long seed = from; seed <= to; seed++) {
                seeds.add(seed);
            }
        }
        return seeds;
    }
}
