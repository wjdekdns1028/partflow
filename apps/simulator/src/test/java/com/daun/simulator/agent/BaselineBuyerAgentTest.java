package com.daun.simulator.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.BomNode;
import com.daun.simulator.client.PartflowDtos.ClockResult;
import com.daun.simulator.client.PartflowDtos.Mrp;
import com.daun.simulator.client.PartflowDtos.Stock;
import com.daun.simulator.client.PartflowDtos.Usage;
import com.daun.simulator.client.PartflowDtos.Vehicle;
import com.daun.simulator.config.MeasureProperties;
import com.daun.simulator.config.MeasureProperties.Mode;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;
import com.daun.simulator.support.FakePartflowApi;
import com.daun.simulator.support.ScriptedPartflow;
import com.daun.simulator.support.TestProps;
import com.daun.simulator.kpi.KpiRecorder;
import com.daun.simulator.kpi.KpiReports;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 요구사항 10.1: 기준 방식(BASELINE)의 정기·긴급 발주. 부품다있소는 가짜다. */
class BaselineBuyerAgentTest {

    static final LocalDateTime START = TestProps.START;      // 2026-12-01(화) 06:00

    final SimProperties properties = TestProps.calm("1");

    private static void steps(SimEngine engine, int count) {
        for (int i = 0; i < count; i++) {
            assertThat(engine.step()).isTrue();
        }
    }

    private SimEngine engine(FakePartflowApi api, SimWorld world, MeasureProperties measure, Agent... more) {
        Agent[] agents = new Agent[more.length + 1];
        System.arraycopy(more, 0, agents, 0, more.length);
        agents[more.length] = new KpiRecorder(properties, measure, world, new KpiReports(measure, new ObjectMapper()));
        SimEngine engine = new SimEngine(properties, api, world, List.of(agents));
        engine.reset();
        return engine;
    }

    /** 완성차 한 대에 모터 4개, 볼트 60개가 들어가는 BOM. */
    private static BomNode bom() {
        return new BomNode("V-DA1", 1, List.of(
                new BomNode("A-DOOR", 4, List.of(new BomNode("P-MTR", 4, List.of()), new BomNode("P-BLT", 24, null))),
                new BomNode("P-BLT", 36, List.of())));
    }

    @Test
    void 정기_발주량은_지난주_사용량에_배수를_곱해_올림한다() {
        assertThat(BaselineBuyerAgent.regularQty(100, 1.1)).isEqualTo(110);
        assertThat(BaselineBuyerAgent.regularQty(101, 1.1)).isEqualTo(112);      // 111.1 → 112
        assertThat(BaselineBuyerAgent.regularQty(100, 1.3)).isEqualTo(130);
        assertThat(BaselineBuyerAgent.regularQty(0, 1.1)).isZero();
    }

    @Test
    void 긴급_발주량은_하루_사용량에_다음_정기_발주까지_남은_일수를_곱한다() {
        LocalDateTime nextRegular = LocalDateTime.parse("2026-12-07T06:00:00");
        // 주간 70개 → 하루 10개. 12-04 10:00에서 12-07 06:00까지 68시간 → 3일(올림)
        assertThat(BaselineBuyerAgent.urgentQty(70, LocalDateTime.parse("2026-12-04T10:00:00"), nextRegular))
                .isEqualTo(30);
        // 하루가 안 남아도 최소 1일분
        assertThat(BaselineBuyerAgent.urgentQty(70, LocalDateTime.parse("2026-12-07T05:00:00"), nextRegular))
                .isEqualTo(10);
        assertThat(BaselineBuyerAgent.urgentQty(0, LocalDateTime.parse("2026-12-04T10:00:00"), nextRegular)).isZero();
    }

    @Test
    void 정기_발주는_그_시각_뒤의_첫_월요일_06시다() {
        // 시작일 12-01은 화요일
        assertThat(BaselineBuyerAgent.nextMonday(START)).isEqualTo(LocalDateTime.parse("2026-12-07T06:00:00"));
        assertThat(BaselineBuyerAgent.nextMonday(LocalDateTime.parse("2026-12-07T06:00:00")))
                .isEqualTo(LocalDateTime.parse("2026-12-14T06:00:00"));
        assertThat(BaselineBuyerAgent.nextMonday(LocalDateTime.parse("2026-12-07T05:00:00")))
                .isEqualTo(LocalDateTime.parse("2026-12-07T06:00:00"));
    }

    @Test
    void PARTFLOW_모드에서는_구매_담당자가_아무것도_하지_않는다() {
        FakePartflowApi api = new FakePartflowApi();
        api.bom = bom();
        MeasureProperties measure = TestProps.measure();
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure, new BaselineBuyerAgent(properties, measure, world));

        steps(engine, 24 * 8);

        assertThat(api.measureCalls).noneMatch(c -> c.startsWith("order") || c.startsWith("usage"));
    }

    @Test
    void 첫_정기_발주는_가정한_생산_대수에_대당_소요량과_배수를_곱한다() {
        FakePartflowApi api = new FakePartflowApi();
        api.bom = bom();
        MeasureProperties measure = TestProps.measure(Mode.BASELINE, 1.1);
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure, new BaselineBuyerAgent(properties, measure, world));

        steps(engine, 1);

        // STD 73.5대 + PRM 24.5대 = 98대. 모터 4개 × 98 × 1.1 = 431.2 → 432, 볼트 60개 × 98 × 1.1 = 6468
        assertThat(api.measureCalls).filteredOn(c -> c.startsWith("order")).containsExactly(
                "order 2026-12-01T06:00 P-MTR 432 needBy=2026-12-04T06:00",
                "order 2026-12-01T06:00 P-BLT 6468 needBy=2026-12-04T06:00");
        assertThat(api.measureCalls).filteredOn(c -> c.startsWith("send")).containsExactly(
                "send 2026-12-01T06:00 PO-001", "send 2026-12-01T06:00 PO-002");
    }

    @Test
    void 매주_월요일_06시에_지난주_사용량에_배수를_곱해_발주한다() {
        FakePartflowApi api = new FakePartflowApi();
        api.bom = bom();
        api.usageRows = List.of(new Usage("P-MTR", 300), new Usage("P-BLT", 0));
        MeasureProperties measure = TestProps.measure(Mode.BASELINE, 1.3);
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure, new BaselineBuyerAgent(properties, measure, world));

        steps(engine, 24 * 6);      // 12-07(월) 06:00까지

        assertThat(api.measureCalls).contains("usage 2026-11-30T06:00~2026-12-07T06:00");
        // 300 × 1.3 = 390. 사용량이 0인 볼트는 발주하지 않는다
        assertThat(api.measureCalls).filteredOn(c -> c.startsWith("order 2026-12-07"))
                .containsExactly("order 2026-12-07T06:00 P-MTR 390 needBy=2026-12-10T06:00");
    }

    @Test
    void 라인이_부품_부족으로_멈추면_부족한_품목을_긴급_발주하고_오는_중에는_또_내지_않는다() {
        ScriptedPartflow api = new ScriptedPartflow() {
            @Override
            public ApiResult<Vehicle> produce(LocalDateTime at) {
                measureCalls.add("produce " + at);
                return ApiResult.failed(409, "INSUFFICIENT_STOCK", "부품이 부족합니다", java.util.Map.of("missing",
                        List.of(java.util.Map.of("itemCode", "P-MTR", "required", 4, "available", 0))));
            }
        };
        api.bom = bom();
        MeasureProperties measure = TestProps.measure(Mode.BASELINE, 1.1);
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure, new BaselineBuyerAgent(properties, measure, world),
                new LineAgent(properties, world, new ServiceShopAgent(properties, world)));

        steps(engine, 3);

        // 주간 사용량 가정: 모터 392개(98대 × 4) → 하루 56개. 12-01 06:00에서 12-07 06:00까지 6일 → 336개
        assertThat(api.measureCalls).filteredOn(c -> c.contains("urgent"))
                .containsExactly("order 2026-12-01T06:00 P-MTR 336 needBy=2026-12-01T06:00 urgent");
        assertThat(world.urgentInFlight()).containsKey("P-MTR");
        assertThat(engine.stats().get(SimStats.LINE_STOPS)).isEqualTo(1);
    }
}
