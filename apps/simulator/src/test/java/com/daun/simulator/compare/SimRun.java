package com.daun.simulator.compare;

import java.util.ArrayList;
import java.util.List;

import org.springframework.context.ConfigurableApplicationContext;

import com.daun.simulator.SimulatorApplication;
import com.daun.simulator.config.MeasureProperties.Mode;
import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.engine.SimLoop;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld.Mark;
import com.daun.simulator.kpi.KpiRecorder;
import com.daun.simulator.kpi.KpiReport;

/**
 * 헤드리스 실행 한 번(FR-KPI-04): 시뮬레이터를 화면 없이 띄워 MAX 배속으로 정해진 가상 날수를 돌리고
 * 결과를 돌려준다. 부품다있소와는 HTTP로만 통신한다.
 *
 * @param errors        시뮬레이터가 센 에러 건수
 * @param stoppedReason 멈춘 이유(정해진 날수에 도달했는지, 장애로 멈췄는지)
 * @param marks         실행 중에 남긴 표식(딜러 주문, 사건 등). 두 방식의 외부 조건이 같은지 확인할 때 쓴다
 * @param realSeconds   걸린 실제 시간
 */
public record SimRun(String label, long seed, KpiReport report, long errors, String stoppedReason,
        List<Mark> marks, double realSeconds) {

    /** 실행 조건. */
    public record Case(String label, Mode mode, double orderFactor) {

        public static final Case BASELINE_11 = new Case("BASELINE 1.1", Mode.BASELINE, 1.1);
        public static final Case BASELINE_13 = new Case("BASELINE 1.3", Mode.BASELINE, 1.3);
        public static final Case PARTFLOW = new Case("PARTFLOW", Mode.PARTFLOW, 1.1);
    }

    public static SimRun run(String partflowUrl, Case c, long seed, int days, String reportDir, String commit,
            boolean quiet) {
        long started = System.nanoTime();
        List<String> args = new ArrayList<>(List.of(
                "--server.port=0",
                "--sim.random-seed=" + seed,
                "--sim.mode=" + c.mode(),
                "--sim.baseline.order-factor=" + c.orderFactor(),
                "--sim.days=" + days,
                "--sim.speed=MAX",
                "--sim.loop-enabled=false",
                "--sim.reset-on-start=true",
                "--sim.partflow.base-url=" + partflowUrl,
                "--sim.report.dir=" + (reportDir == null ? "" : reportDir),
                "--sim.report.commit=" + (commit == null ? "" : commit),
                "--spring.main.banner-mode=off",
                "--spring.jmx.enabled=false"));
        if (quiet) {
            args.add("--logging.level.root=WARN");
        }
        try (ConfigurableApplicationContext context = SimulatorApplication.builder()
                .run(args.toArray(String[]::new))) {
            SimEngine engine = context.getBean(SimEngine.class);
            context.getBean(SimLoop.class).runUntilPaused();
            KpiReport report = context.getBean(KpiRecorder.class).report(engine.now());
            return new SimRun(c.label(), seed, report, engine.stats().get(SimStats.ERRORS), engine.stoppedReason(),
                    engine.read(e -> List.copyOf(e.world().marks())),
                    (System.nanoTime() - started) / 1_000_000_000.0);
        }
    }

    public List<String> marksOf(String type) {
        return marks.stream().filter(m -> m.type().equals(type)).map(m -> m.at() + " " + m.detail()).toList();
    }

    public List<String> timesOf(String type) {
        return marks.stream().filter(m -> m.type().equals(type)).map(m -> m.at().toString()).toList();
    }
}
