package com.daun.simulator.kpi;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.daun.simulator.agent.DealerAgent;
import com.daun.simulator.agent.LineAgent;
import com.daun.simulator.agent.ServiceShopAgent;
import com.daun.simulator.agent.SupplierAgent;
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
import com.fasterxml.jackson.databind.ObjectMapper;

/** 요구사항 10.1·10.4: 기준 방식의 발주, KPI 기록과 전송, 리콜 범위. 부품다있소는 가짜다. */
class MeasureAgentsTest {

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
    void 긴급_발주는_준비_시간이_절반이다_올림() {
        assertThat(com.daun.simulator.agent.ShipmentSchedule.urgentPrepHours(8)).isEqualTo(4);
        assertThat(com.daun.simulator.agent.ShipmentSchedule.urgentPrepHours(9)).isEqualTo(5);
        assertThat(com.daun.simulator.agent.ShipmentSchedule.urgentPrepHours(1)).isEqualTo(1);
    }

    @Test
    void 어느_쪽이_유리한지는_지표의_방향으로_정한다() {
        assertThat(com.daun.simulator.api.ReportControllerTestAccess.better("revenue", 100, 120, true))
                .isEqualTo("PARTFLOW");
        assertThat(com.daun.simulator.api.ReportControllerTestAccess.better("lineStopHours", 10, 12, false))
                .isEqualTo("BASELINE");
        assertThat(com.daun.simulator.api.ReportControllerTestAccess.better("recallCount", 5, 5, false))
                .isEqualTo("SAME");
    }

    @Test
    void 정각마다_재고_금액을_표본으로_넣고_실적을_보낸다() {
        ScriptedPartflow api = new ScriptedPartflow();
        api.produceFallback = "OK";
        api.stock = List.of(new Stock("P-MTR", 100), new Stock("P-BLT", 1000), new Stock("A-DOOR", 5));
        MeasureProperties measure = TestProps.measure();
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure,
                new LineAgent(properties, world, new ServiceShopAgent(properties, world)));

        steps(engine, 2);

        // 모터 100 × 6만 + 볼트 1000 × 200원 = 620만. 단가가 없는 품목은 0원으로 친다
        assertThat(world.kpi().series()).hasSize(2);
        assertThat(world.kpi().series().get(1).avgInventoryValue()).isEqualTo(6_200_000L);
        // 06:00, 07:00, 08:00에 한 대씩. 08:00의 표본은 그 시각의 생산보다 먼저 잡힐 수 있어 2~3대다
        assertThat(api.measureCalls).filteredOn(c -> c.startsWith("kpi")).hasSize(2)
                .first().asString().startsWith("kpi 2026-12-01T07:00 PARTFLOW revenue=");
        assertThat(world.kpi().current(START.plusHours(2)).producedStd()).isEqualTo(3);
    }

    @Test
    void PARTFLOW의_리콜_대상은_리콜_조회의_수다() {
        FakePartflowApi api = new FakePartflowApi();
        api.recalls = 7;
        MeasureProperties measure = TestProps.measure();
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure);
        steps(engine, 1);
        assertThat(world.kpi().current(START.plusHours(1)).recallVehicles()).isZero();

        world.issue(START.plusHours(1), "MTR-261201-001", "P-MTR");
        steps(engine, 1);

        KpiPoint point = world.kpi().current(START.plusHours(2));
        assertThat(point.recallVehicles()).isEqualTo(7);
        assertThat(point.recallIssues()).isEqualTo(1);
        assertThat(api.measureCalls).noneMatch(c -> c.startsWith("range"));
    }

    @Test
    void BASELINE의_리콜_대상은_LOT_입고부터_이슈_등록까지_그_품목을_쓴_차의_합집합이다() {
        FakePartflowApi api = new FakePartflowApi();
        api.bom = bom();
        api.recalls = 2;                // LOT 추적 결과는 쓰지 않는다
        api.rangeVins = List.of("VIN-1", "VIN-2", "VIN-3");
        MeasureProperties measure = TestProps.measure(Mode.BASELINE, 1.1);
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure);
        steps(engine, 1);

        world.lotReceived("MTR-261201-001", "P-MTR", LocalDateTime.parse("2026-12-01T06:30:00"));
        world.issue(LocalDateTime.parse("2026-12-01T07:10:00"), "MTR-261201-001", null);
        world.issue(LocalDateTime.parse("2026-12-01T07:20:00"), "TIR-INIT-001", null);      // 초기 재고 LOT
        steps(engine, 1);

        assertThat(api.measureCalls).filteredOn(c -> c.startsWith("range")).containsExactly(
                "range P-MTR 2026-12-01T06:30~2026-12-01T07:10",
                "range P-TIR 2026-12-01T00:00~2026-12-01T07:20");
        KpiPoint point = world.kpi().current(START.plusHours(2));
        assertThat(point.recallVehicles()).as("같은 차는 한 번만 센다").isEqualTo(3);
        assertThat(point.recallIssues()).isEqualTo(2);
    }

    @Test
    void 긴급이거나_지연인_발주를_협력사가_확인하면_긴급_발주로_센다() {
        ScriptedPartflow api = new ScriptedPartflow() {
            @Override
            public ApiResult<List<com.daun.simulator.client.PartflowDtos.PurchaseOrder>> supplierOrders(
                    LocalDateTime at, String supplierCode, List<String> statuses) {
                ApiResult<List<com.daun.simulator.client.PartflowDtos.PurchaseOrder>> found = super.supplierOrders(at,
                        supplierCode, statuses);
                // PO-LATE는 late, PO-URGENT는 urgent로 바꿔 돌려준다
                return ApiResult.ok(200, found.body().stream().map(po -> new com.daun.simulator.client.PartflowDtos
                        .PurchaseOrder(po.poNo(), po.supplierCode(), po.itemCode(), po.qty(), po.receivedQty(),
                        po.shippableQty(), po.status(), po.needBy(), po.poNo().equals("PO-URGENT"),
                        po.poNo().equals("PO-LATE"))).toList());
            }
        };
        api.addOrder("SUP-03", "PO-NORMAL", 10);
        api.addOrder("SUP-03", "PO-LATE", 10);
        api.addOrder("SUP-03", "PO-URGENT", 10);
        MeasureProperties measure = TestProps.measure();
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure, new SupplierAgent(world));

        steps(engine, 5);

        assertThat(world.kpi().current(START.plusHours(5)).urgentOrders()).isEqualTo(2);
        // 성진프레스의 준비 시간은 8시간. 긴급은 절반인 4시간 뒤(10:00)에 출하한다
        assertThat(api.calls).filteredOn(c -> c.startsWith("ship")).hasSize(1)
                .first().asString().contains("ship 2026-12-01T10:00").contains("PO-URGENT");
    }

    @Test
    void BASELINE인데_부품다있소가_MRP를_돌리면_에러로_세고_멈춘다() {
        FakePartflowApi api = new FakePartflowApi() {
            @Override
            public ApiResult<ClockResult> clock(LocalDateTime at, int speed) {
                return ApiResult.ok(200, new ClockResult(at, speed,
                        at.getHour() == 12 ? new Mrp("MRP-1", "COMPLETED") : null));
            }
        };
        api.bom = bom();
        MeasureProperties measure = TestProps.measure(Mode.BASELINE, 1.1);
        SimWorld world = new SimWorld(properties, measure);
        SimEngine engine = engine(api, world, measure);

        steps(engine, 6);       // 12:00 시계에서 MRP 결과가 온다

        assertThat(engine.speed().paused()).isTrue();
        assertThat(engine.stoppedReason()).contains("BASELINE", "MRP");
        assertThat(engine.stats().get(SimStats.ERRORS)).isEqualTo(1);
    }

    @Test
    void sim_days를_주면_그_날수에서_멈추고_리포트를_만든다() {
        FakePartflowApi api = new FakePartflowApi();
        MeasureProperties base = TestProps.measure();
        MeasureProperties measure = new MeasureProperties(base.mode(), 1, base.baseline(), base.economics(),
                base.report());
        SimWorld world = new SimWorld(properties, measure);
        KpiRecorder recorder = new KpiRecorder(properties, measure, world,
                new KpiReports(measure, new ObjectMapper()));
        SimEngine engine = new SimEngine(properties, api, world, List.of(new DealerAgent(properties, world), recorder));
        engine.reset();

        steps(engine, 24);

        assertThat(engine.speed().paused()).isTrue();
        assertThat(engine.stoppedReason()).contains("2026-12-02T06:00");
        KpiReport report = recorder.report(engine.now());
        assertThat(report.label()).isEqualTo("PARTFLOW");
        assertThat(report.seed()).isEqualTo(42);
        assertThat(report.endTime()).isEqualTo(LocalDateTime.parse("2026-12-02T06:00:00"));
        assertThat(report.series()).hasSize(24);
        assertThat(report.generatedAt()).matches("\\d{4}-\\d{2}-\\d{2}");
    }

    @Test
    void 리포트_이름은_배수가_기본값이_아니면_뒤에_붙인다() {
        assertThat(TestProps.measure().label()).isEqualTo("PARTFLOW");
        assertThat(TestProps.measure(Mode.BASELINE, 1.1).label()).isEqualTo("BASELINE");
        assertThat(TestProps.measure(Mode.BASELINE, 1.3).label()).isEqualTo("BASELINE-1.3");
    }
}
