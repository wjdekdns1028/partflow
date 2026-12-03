package com.daun.simulator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.daun.simulator.agent.EventAgent;
import com.daun.simulator.agent.QualityOfficerAgent;
import com.daun.simulator.agent.ServiceShopAgent;
import com.daun.simulator.agent.SupplierAgent;
import com.daun.simulator.engine.SimStats;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * M7 완료 기준 ③, 품질 시나리오(MAX 속도 14일): 1일차에 HIDDEN_DEFECT를 수동 주입하고 고장 확률·발생 시점을
 * 올려, 숨은 불량 → 클레임 → QUALITY_SUSPECT → 품질 이슈 등록(FR-SIM-15) → 리콜 목록까지 이어지는 것을 확인.
 *
 * <p>숨은 불량 LOT이 들어간 차는 생산 24~72시간 뒤 반드시 고장 나고, 그 밖의 고장은 없다. 랜덤 사건은 끈다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.name=simulator",
        "sim.random-seed=42",
        "sim.speed=MAX",
        "sim.stop-at=2026-12-15T06:00:00",
        "sim.reset-on-start=false",
        "sim.loop-enabled=false",
        "sim.claim.min-hours=24",
        "sim.claim.max-hours=72",
        "sim.claim.base-rate=0",
        "sim.claim.defect-rate=1.0",
        "sim.events.halt-rate=0",
        "sim.events.logistics-delay-rate=0",
        "sim.events.hidden-defect-rate=0"})
class QualityScenarioTest extends SimE2eTest {

    private static final String RECALLS = "/api/recalls?page=0&size=200";
    private static final String DEFECT_SUPPLIER = "SUP-05";     // 세진타이어(P-TIR)

    @Autowired
    EventAgent events;

    @Test
    void 숨은_불량이_클레임과_의심_LOT을_거쳐_리콜_목록까지_이어진다() {
        engine.reset();
        assertThat(engine.initialized()).isTrue();
        // 1일차(시작 시각)에 주입한다
        LocalDateTime injectedAt = engine.between(context ->
                events.inject(context, EventAgent.HIDDEN_DEFECT, DEFECT_SUPPLIER, null)).simTime();
        assertThat(vins(partflow.get(RECALLS))).isEmpty();

        // MAX 속도: 쉬지 않고 stop-at(14일 뒤)까지
        loop.runUntilPaused();

        assertThat(engine.stoppedReason()).contains("stop-at");
        assertThat(engine.now()).isEqualTo(LocalDateTime.parse("2026-12-15T06:00:00"));
        assertThat(errorCount()).isZero();

        // 숨은 불량 LOT은 하나다
        assertThat(world.defectLots()).hasSize(1);
        String defectLot = world.defectLots().iterator().next();
        LocalDateTime lotReceivedAt = world.firstMark(SupplierAgent.MARK_DEFECT_LOT).at();
        LocalDateTime firstClaimAt = world.firstMark(ServiceShopAgent.MARK_CLAIM).at();
        LocalDateTime suspectAt = world.firstMark(QualityOfficerAgent.MARK_SUSPECT).at();
        LocalDateTime issueAt = world.firstMark(QualityOfficerAgent.MARK_ISSUE).at();

        // 클레임 → QUALITY_SUSPECT(부품다있소가 3건째부터 낸다) → 담당자가 24시간 뒤 등록
        assertThat(stat(SimStats.CLAIMS)).isGreaterThanOrEqualTo(3);
        assertThat(partflow.count("Suspect")).isPositive();
        assertThat(world.firstMark(QualityOfficerAgent.MARK_SUSPECT).detail()).isEqualTo(defectLot);
        assertThat(issueAt).isEqualTo(suspectAt.plusHours(24));
        assertThat(stat(SimStats.ISSUES)).isEqualTo(1);
        assertThat(lotReceivedAt).isBefore(firstClaimAt);
        assertThat(firstClaimAt).isBefore(suspectAt);

        // 리콜 목록 = 그 LOT이 들어간 차 전체(정방향 추적 결과와 같다)
        List<String> recalled = vins(partflow.get(RECALLS));
        List<String> traced = vins(content(partflow.get("/api/trace/lots/" + defectLot + "/vehicles?page=0&size=200")));
        assertThat(recalled).isNotEmpty().containsExactlyInAnyOrderElementsOf(traced);
        for (JsonNode recall : content(partflow.get(RECALLS))) {
            assertThat(recall.path("lotNos").toString()).contains(defectLot);
        }

        report("quality-scenario", """
                시드 42, MAX 속도, 가상 14일, 숨은 불량 차량의 고장 100%%(생산 24~72시간 뒤), 랜덤 사건 없음
                숨은 불량 주입: %s (%s의 다음 납품)
                불량 LOT 입고: %s (%s)
                첫 클레임: %s / 클레임 %d건
                의심 LOT 발견(QUALITY_SUSPECT 뒤 첫 조회): %s
                품질 이슈 등록 = 리콜 목록 등장: %s
                숨은 불량 주입 → 리콜 목록: %s
                불량 LOT 입고 → 리콜 목록: %s
                리콜 대상 차량: %d대 / 에러 건수: %d
                """.formatted(injectedAt, DEFECT_SUPPLIER, lotReceivedAt, defectLot, firstClaimAt,
                stat(SimStats.CLAIMS), suspectAt, issueAt, hours(injectedAt, issueAt), hours(lotReceivedAt, issueAt),
                recalled.size(), errorCount()));
    }

    private static JsonNode content(JsonNode node) {
        return node.isArray() ? node : node.path("content");
    }

    private static List<String> vins(JsonNode rows) {
        List<String> vins = new ArrayList<>();
        content(rows).forEach(row -> vins.add(row.path("vin").asText()));
        return vins;
    }
}
