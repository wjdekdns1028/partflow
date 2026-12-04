package com.daun.simulator.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.daun.simulator.client.PartflowDtos.Suspect;
import com.daun.simulator.client.PartflowDtos.UsedLot;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;
import com.daun.simulator.support.ScriptedPartflow;
import com.daun.simulator.support.TestProps;

/** 정비소·품질 담당자(FR-SIM-14·15)와 랜덤 사건(5.4, FR-SIM-20). */
class QualityEventAgentsTest {

    private static final SimProperties.Events NO_EVENTS = new SimProperties.Events(12, 0, 24, 0, 6, 0);

    private final ScriptedPartflow api = new ScriptedPartflow();
    private SimWorld world;
    private EventAgent events;

    private SimEngine engine(SimProperties properties) {
        world = new SimWorld(properties, TestProps.measure());
        events = new EventAgent(properties, world);
        SimEngine engine = new SimEngine(properties, api, world, List.of(new DealerAgent(properties),
                new SupplierAgent(world), new LineAgent(properties, world, new ServiceShopAgent(properties, world)),
                new QualityOfficerAgent(properties, world), events));
        engine.reset();
        return engine;
    }

    private static SimProperties quiet() {
        return TestProps.withEvents(TestProps.calm("MAX"), NO_EVENTS);
    }

    private static void steps(SimEngine engine, int count) {
        for (int i = 0; i < count; i++) {
            assertThat(engine.step()).isTrue();
        }
    }

    private List<String> calls(String prefix) {
        return api.calls.stream().filter(call -> call.startsWith(prefix)).toList();
    }

    private EventAgent.Injected inject(SimEngine engine, String type, String supplierCode, String lotNo) {
        return engine.between(context -> events.inject(context, type, supplierCode, lotNo));
    }

    // ---- 정비소 ----

    @Test
    void 숨은_불량_LOT이_들어간_차는_정해진_시간_뒤_그_LOT_번호로_클레임이_들어온다() {
        // 고장 시점 72시간 고정, 숨은 불량이면 반드시 고장, 아니면 고장 없음
        SimEngine engine = engine(TestProps.withClaim(quiet(), new SimProperties.Claim(72, 72, 0.0, 1.0)));
        world.defectLots().add("LOT-BAD");
        api.lotsPerVehicle = List.of(new UsedLot("P-TIR", "LOT-OK", 4), new UsedLot("P-MTR", "LOT-BAD", 4));
        api.produceScript.addAll(List.of("OK", "OK"));

        steps(engine, 74);

        assertThat(calls("claim ")).containsExactly(
                "claim 2026-12-04T06:00 VIN-0001 P-MTR lot=LOT-BAD",
                "claim 2026-12-04T07:00 VIN-0002 P-MTR lot=LOT-BAD");
        assertThat(engine.stats().get(SimStats.CLAIMS)).isEqualTo(2);
    }

    @Test
    void 숨은_불량이_없는_차의_고장은_LOT_번호_없이_클레임을_넣는다() {
        SimEngine engine = engine(TestProps.withClaim(quiet(), new SimProperties.Claim(72, 72, 1.0, 1.0)));
        api.produceScript.add("OK");

        steps(engine, 73);

        assertThat(calls("claim ")).containsExactly("claim 2026-12-04T06:00 VIN-0001 P-MTR lot=null");
    }

    @Test
    void 고장_확률이_0이면_클레임이_없다() {
        SimEngine engine = engine(TestProps.withClaim(quiet(), new SimProperties.Claim(72, 72, 0.0, 0.0)));
        world.defectLots().add("LOT-MTR-1");
        api.produceFallback = "OK";

        steps(engine, 120);

        assertThat(calls("claim ")).isEmpty();
    }

    @Test
    void 고장_시점은_설정한_범위_안이다() {
        SimEngine engine = engine(TestProps.withClaim(quiet(), new SimProperties.Claim(10, 30, 1.0, 1.0)));
        api.produceScript.addAll(List.of("OK", "OK", "OK", "OK", "OK", "OK", "OK", "OK"));

        steps(engine, 40);

        List<String> claims = calls("claim ");
        assertThat(claims).hasSize(8);
        for (String claim : claims) {
            int vin = Integer.parseInt(claim.split(" ")[2].substring(4));           // 1대째는 06:00 생산
            LocalDateTime producedAt = TestProps.START.plusHours(vin - 1);
            LocalDateTime claimedAt = LocalDateTime.parse(claim.split(" ")[1]);
            assertThat(claimedAt).isBetween(producedAt.plusHours(10), producedAt.plusHours(30));
        }
    }

    // ---- 품질 담당자 ----

    @Test
    void 의심_LOT을_발견하면_24시간_뒤_품질_이슈로_한_번만_등록한다() {
        SimEngine engine = engine(quiet());
        steps(engine, 3);                                   // 09:00
        api.suspectList.add(new Suspect("LOT-7", "P-MTR", "SUP-04", 3));

        steps(engine, 30);                                  // 계속 의심 목록에 남아 있어도

        assertThat(calls("issue ")).containsExactly("issue 2026-12-02T10:00 LOT-7 SERVICE_CLAIM");
        assertThat(world.firstMark(QualityOfficerAgent.MARK_SUSPECT).at()).isEqualTo("2026-12-01T10:00:00");
        assertThat(engine.stats().get(SimStats.ISSUES)).isEqualTo(1);
    }

    @Test
    void 이미_열린_이슈가_있는_LOT은_에러로_세지_않는다() {
        SimEngine engine = engine(quiet());
        api.suspectList.add(new Suspect("LOT-7", "P-MTR", "SUP-04", 3));
        api.issueError = "ISSUE_ALREADY_OPEN";

        steps(engine, 26);

        assertThat(calls("issue ")).hasSize(1);
        assertThat(engine.stats().get(SimStats.ERRORS)).isZero();
        assertThat(engine.stats().get(SimStats.ISSUES)).isZero();
    }

    @Test
    void 그_밖의_4xx는_에러로_세고_계속_진행한다() {
        SimEngine engine = engine(quiet());
        api.suspectList.add(new Suspect("LOT-7", "P-MTR", "SUP-04", 3));
        api.issueError = "LOT_NOT_FOUND";

        steps(engine, 30);

        assertThat(engine.stats().get(SimStats.ERRORS)).isEqualTo(1);
        assertThat(engine.speed().paused()).isFalse();
        assertThat(engine.now()).isEqualTo(TestProps.START.plusHours(30));
    }

    // ---- 사건 ----

    @Test
    void 수동_공급_중단은_HALT를_알리고_24시간_뒤_RESUME을_알린다() {
        SimEngine engine = engine(quiet());
        steps(engine, 2);                                   // 08:00

        EventAgent.Injected injected = inject(engine, EventAgent.SUPPLIER_HALT, "SUP-04", null);

        assertThat(injected.simTime()).isEqualTo("2026-12-01T08:00:00");
        assertThat(calls("notice ")).containsExactly("notice 2026-12-01T08:00 SUP-04 HALT");
        assertThat(world.supplier("SUP-04").haltedAt(engine.now())).isTrue();

        steps(engine, 24);
        assertThat(calls("notice ")).containsExactly("notice 2026-12-01T08:00 SUP-04 HALT",
                "notice 2026-12-02T08:00 SUP-04 RESUME");
        assertThat(world.supplier("SUP-04").haltedUntil()).isNull();
    }

    @Test
    void 중단_중에_다시_중단하면_연장되고_RESUME은_연장된_시각에_한_번만_나간다() {
        SimEngine engine = engine(quiet());
        inject(engine, EventAgent.SUPPLIER_HALT, "SUP-04", null);          // 06:00 ~ 다음 날 06:00
        steps(engine, 20);
        inject(engine, EventAgent.SUPPLIER_HALT, "SUP-04", null);          // 02:00 ~ 그다음 날 02:00

        steps(engine, 30);

        assertThat(calls("notice ").stream().filter(c -> c.endsWith("RESUME")))
                .containsExactly("notice 2026-12-03T02:00 SUP-04 RESUME");
    }

    @Test
    void 협력사를_정하지_않으면_임의_협력사가_걸리고_모르는_협력사는_거절한다() {
        SimEngine engine = engine(quiet());

        EventAgent.Injected injected = inject(engine, EventAgent.SUPPLIER_HALT, null, null);

        assertThat(world.suppliers()).containsKey(injected.supplierCode());
        assertThatThrownBy(() -> inject(engine, EventAgent.SUPPLIER_HALT, "SUP-99", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> inject(engine, "EARTHQUAKE", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 물류_지연은_운송_중인_납품마다_eta를_6시간_늦춘다() {
        SimEngine engine = engine(quiet());
        api.addOrder("SUP-06", "PO-1", 100);                // 08:00 출하, eta 10:00
        api.addOrder("SUP-05", "PO-2", 50);                 // 10:00 출하, eta 14:00
        steps(engine, 3);                                   // 09:00: PO-1만 운송 중

        inject(engine, EventAgent.LOGISTICS_DELAY, null, null);
        steps(engine, 8);

        assertThat(calls("delay ")).containsExactly("delay 2026-12-01T09:00 DLV-SUP-06-0001 eta=2026-12-01T16:00");
        assertThat(calls("receive ")).containsExactly(
                "receive 2026-12-01T14:00 DLV-SUP-05-0001 pass=50 fail=0",
                "receive 2026-12-01T16:00 DLV-SUP-06-0001 pass=100 fail=0");
    }

    @Test
    void 숨은_불량은_그_협력사의_다음_납품_LOT_하나에만_걸리고_부품다있소를_부르지_않는다() {
        SimEngine engine = engine(quiet());
        api.addOrder("SUP-06", "PO-1", 100);
        api.addOrder("SUP-05", "PO-2", 50);
        api.calls.clear();

        inject(engine, EventAgent.HIDDEN_DEFECT, "SUP-06", null);
        assertThat(api.calls).isEmpty();

        steps(engine, 4);                                   // PO-1 입고(10:00) → LOT-1
        assertThat(world.defectLots()).containsExactly("LOT-1");
        assertThat(world.supplier("SUP-06").hiddenDefectPending()).isFalse();
        assertThat(world.firstMark(SupplierAgent.MARK_DEFECT_LOT).at()).isEqualTo("2026-12-01T10:00:00");

        api.addOrder("SUP-06", "PO-3", 100);
        steps(engine, 10);                                  // 다른 협력사와 그 뒤 납품은 정상
        assertThat(world.defectLots()).containsExactly("LOT-1");
    }

    @Test
    void 협력사_불량_통보는_SUPPLIER_NOTICE로_등록한다_LOT을_안_주면_마지막_납품_LOT이다() {
        SimEngine engine = engine(quiet());
        api.addOrder("SUP-06", "PO-1", 100);
        steps(engine, 5);

        EventAgent.Injected injected = inject(engine, EventAgent.SUPPLIER_RECALL_NOTICE, "SUP-06", null);
        inject(engine, EventAgent.SUPPLIER_RECALL_NOTICE, null, "LOT-X");

        assertThat(injected.lotNo()).isEqualTo("LOT-1");
        assertThat(calls("issue ")).containsExactly("issue 2026-12-01T11:00 LOT-1 SUPPLIER_NOTICE",
                "issue 2026-12-01T11:00 LOT-X SUPPLIER_NOTICE");
    }

    @Test
    void 불량_통보에_LOT을_정할_수_없거나_부품다있소가_거절하면_400감이고_에러로_세지_않는다() {
        SimEngine engine = engine(quiet());

        assertThatThrownBy(() -> inject(engine, EventAgent.SUPPLIER_RECALL_NOTICE, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> inject(engine, EventAgent.SUPPLIER_RECALL_NOTICE, "SUP-06", null))
                .isInstanceOf(IllegalArgumentException.class);     // 아직 납품한 LOT이 없다
        api.issueError = "LOT_NOT_FOUND";
        assertThatThrownBy(() -> inject(engine, EventAgent.SUPPLIER_RECALL_NOTICE, null, "LOT-없음"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(engine.stats().get(SimStats.ERRORS)).isZero();
    }

    @Test
    void 사건은_매일_12시에_굴린다_확률이_1이면_매일_일어난다() {
        SimEngine engine = engine(TestProps.withEvents(TestProps.calm("MAX"),
                new SimProperties.Events(12, 1.0, 24, 1.0, 6, 1.0)));

        steps(engine, 5);                                   // 11:00
        assertThat(calls("notice ")).isEmpty();
        steps(engine, 1 + 24);                              // 다음 날 12:00

        List<String> halts = calls("notice ").stream().filter(c -> c.endsWith("HALT")).toList();
        assertThat(halts).hasSize(2);
        assertThat(halts.get(0)).startsWith("notice 2026-12-01T12:00 SUP-0");
        assertThat(halts.get(1)).startsWith("notice 2026-12-02T12:00 SUP-0");
        assertThat(engine.stats().get(SimStats.HALTS)).isEqualTo(2);
        assertThat(engine.stats().get(SimStats.LOGISTICS_DELAYS)).isEqualTo(2);
        assertThat(engine.stats().get(SimStats.HIDDEN_DEFECTS)).isEqualTo(2);
    }

    @Test
    void 확률이_0이면_사건이_없다() {
        SimEngine engine = engine(quiet());

        steps(engine, 24 * 5);

        assertThat(calls("notice ")).isEmpty();
        assertThat(engine.stats().get(SimStats.HALTS)).isZero();
        assertThat(engine.stats().get(SimStats.HIDDEN_DEFECTS)).isZero();
    }
}
