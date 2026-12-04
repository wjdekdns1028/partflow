package com.daun.partflow.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;

/** 요구사항 6.3·6.6·6.7: 스냅샷, 공장 패널, 협력사 패널 API와 CORS. */
class WorldApiTest extends ProductionIntegrationTest {

    @org.springframework.beans.factory.annotation.Autowired
    com.daun.partflow.world.application.KpiBoard kpiBoard;

    // ---------- 스냅샷 ----------

    @Test
    void 스냅샷_시드_상태() throws Exception {
        JsonNode snapshot = json(mvc.perform(get("/api/world/snapshot")).andExpect(status().isOk()));

        assertThat(fields(snapshot)).containsExactly("simTime", "speed", "line", "producedTotal", "suppliers",
                "inTransit", "recentVehicles", "openIssues", "suspects", "kpi");
        assertThat(snapshot.get("kpi").isNull()).as("실적을 받은 적이 없으면 null").isTrue();
        assertThat(snapshot.get("suspects")).isEmpty();
        assertThat(snapshot.get("simTime").asText()).isEqualTo("2026-12-01T06:00:00");
        assertThat(snapshot.get("speed").asInt()).isZero();
        assertThat(fields(snapshot.get("line"))).containsExactly("status", "reason");
        assertThat(snapshot.get("line").get("status").asText()).isEqualTo("RUNNING");
        assertThat(snapshot.get("line").get("reason").isNull()).isTrue();
        assertThat(snapshot.get("producedTotal").asInt()).isZero();
        assertThat(snapshot.get("suppliers")).hasSize(6);
        assertThat(fields(snapshot.get("suppliers").get(3))).containsExactly("code", "name", "status");
        assertThat(snapshot.get("suppliers").get(3).get("code").asText()).isEqualTo("SUP-04");
        assertThat(snapshot.get("suppliers").get(3).get("name").asText()).isEqualTo("동아전장");
        assertThat(snapshot.get("suppliers").get(3).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(snapshot.get("inTransit")).isEmpty();
        assertThat(snapshot.get("recentVehicles")).isEmpty();
        assertThat(snapshot.get("openIssues")).isEmpty();
    }

    @Test
    void 스냅샷은_마지막으로_받은_실적을_담는다() throws Exception {
        mvc.perform(post("/api/sim/kpi").contentType(MediaType.APPLICATION_JSON).content("""
                {"mode":"PARTFLOW","seed":42,"revenue":640000000,"lineStopHours":1.5,
                 "avgInventoryValue":51000000,"recallCount":3,"profit":-12000000}
                """)).andExpect(status().isNoContent());
        try {
            JsonNode kpi = json(mvc.perform(get("/api/world/snapshot")).andExpect(status().isOk())).get("kpi");

            assertThat(fields(kpi)).containsExactly("mode", "seed", "revenue", "lineStopHours", "avgInventoryValue",
                    "recallCount", "profit");
            assertThat(kpi.get("revenue").asLong()).isEqualTo(640_000_000L);
            assertThat(kpi.get("lineStopHours").asDouble()).isEqualTo(1.5);
            assertThat(kpi.get("profit").asLong()).isEqualTo(-12_000_000L);
        } finally {
            kpiBoard.clear();       // 메모리에 남는 값이라 다른 테스트에 넘기지 않는다
        }
    }

    @Test
    void 실적_요청_값이_잘못되면_400이다() throws Exception {
        mvc.perform(post("/api/sim/kpi").contentType(MediaType.APPLICATION_JSON).content("""
                {"mode":"MANUAL","seed":42,"revenue":1,"lineStopHours":0,"avgInventoryValue":1,"recallCount":0,"profit":1}
                """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/sim/kpi").contentType(MediaType.APPLICATION_JSON).content("""
                {"mode":"BASELINE","seed":42,"revenue":-1,"lineStopHours":0,"avgInventoryValue":1,"recallCount":0,"profit":1}
                """)).andExpect(status().isBadRequest());
    }

    @Test
    void 스냅샷은_시계와_운송_중인_납품과_라인_상태를_담는다() throws Exception {
        mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON)
                .content("{\"simTime\":\"2026-12-01T09:00:00\",\"speed\":5}")).andExpect(status().isOk());
        // 납기(12-02 22:00)보다 이른 납품과 늦은 납품
        ship("P-MTR", 8, "DLV-SUP-04-0001", "2026-12-01T09:00:00", "2026-12-01T14:00:00");
        ship("P-MTR", 8, "DLV-SUP-04-0002", "2026-12-01T09:00:00", "2026-12-03T10:00:00");
        // 입고가 끝난 납품은 빠진다
        stock("P-TIR", 4);
        // 협력사 중단
        mvc.perform(post("/api/suppliers/SUP-04/notices").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"HALT\",\"fromAt\":\"2026-12-01T09:00:00\"}"))
                .andExpect(status().is2xxSuccessful());
        // 계획 3대인데 시드 재고로는 2대까지 → 라인 정지
        plan("DA1-STD", 3, "2026-12-02T18:00:00");
        produced(null);
        produced(null);
        produce(null).andExpect(status().isConflict());

        JsonNode snapshot = json(mvc.perform(get("/api/world/snapshot")).andExpect(status().isOk()));

        assertThat(snapshot.get("simTime").asText()).isEqualTo("2026-12-01T09:00:00");
        assertThat(snapshot.get("speed").asInt()).isEqualTo(5);
        assertThat(snapshot.get("line").get("status").asText()).isEqualTo("STOPPED");
        assertThat(snapshot.get("line").get("reason").asText()).contains("P-BLT", "P-MTR");
        assertThat(snapshot.get("producedTotal").asInt()).isEqualTo(2);
        assertThat(snapshot.get("suppliers").get(3).get("status").asText()).isEqualTo("HALTED");

        JsonNode inTransit = snapshot.get("inTransit");
        assertThat(inTransit).hasSize(2);
        assertThat(fields(inTransit.get(0))).containsExactly("deliveryNo", "supplierCode", "shippedAt", "eta", "late");
        assertThat(inTransit.get(0).get("deliveryNo").asText()).isEqualTo("DLV-SUP-04-0001");
        assertThat(inTransit.get(0).get("supplierCode").asText()).isEqualTo("SUP-04");
        assertThat(inTransit.get(0).get("shippedAt").asText()).isEqualTo("2026-12-01T09:00:00");
        assertThat(inTransit.get(0).get("eta").asText()).isEqualTo("2026-12-01T14:00:00");
        assertThat(inTransit.get(0).get("late").asBoolean()).isFalse();
        assertThat(inTransit.get(1).get("deliveryNo").asText()).isEqualTo("DLV-SUP-04-0002");
        assertThat(inTransit.get(1).get("late").asBoolean()).isTrue();
    }

    @Test
    void 스냅샷의_recall과_openIssues는_리콜_목록과_같은_기준이다() throws Exception {
        plan("DA1-STD", 2, "2026-12-02T18:00:00");
        String first = produced("DA1-STD").get("vin").asText();
        String second = produced("DA1-STD").get("vin").asText();

        JsonNode before = json(mvc.perform(get("/api/world/snapshot")));
        assertThat(fields(before.get("recentVehicles").get(0))).containsExactly("vin", "seq", "specCode", "producedAt",
                "recall");
        // 늦게 만든 차가 앞에 온다
        assertThat(before.get("recentVehicles").get(0).get("vin").asText()).isEqualTo(second);
        assertThat(before.get("recentVehicles").get(0).get("specCode").asText()).isEqualTo("DA1-STD");
        assertThat(before.get("recentVehicles").get(1).get("vin").asText()).isEqualTo(first);
        assertThat(before.get("recentVehicles")).allSatisfy(car -> assertThat(car.get("recall").asBoolean()).isFalse());

        // 모터 LOT에 불량 등록 → 두 차 모두 리콜 대상
        String issueNo = json(mvc.perform(post("/api/quality-issues").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lotNo\":\"MTR-INIT-001\",\"source\":\"INSPECTION\",\"description\":\"소음\"}"))
                .andExpect(status().isCreated())).get("issueNo").asText();

        JsonNode open = json(mvc.perform(get("/api/world/snapshot")));
        assertThat(open.get("recentVehicles")).allSatisfy(car -> assertThat(car.get("recall").asBoolean()).isTrue());
        assertThat(open.get("openIssues")).hasSize(1);
        assertThat(fields(open.get("openIssues").get(0))).containsExactly("issueNo", "lotNo", "supplierCode");
        assertThat(open.get("openIssues").get(0).get("issueNo").asText()).isEqualTo(issueNo);
        assertThat(open.get("openIssues").get(0).get("lotNo").asText()).isEqualTo("MTR-INIT-001");
        assertThat(open.get("openIssues").get(0).get("supplierCode").asText()).isEqualTo("SUP-04");
        mvc.perform(get("/api/recalls")).andExpect(jsonPath("$.content.length()").value(2));

        // RELEASE로 닫으면 리콜에서 빠지고 열린 이슈도 없다
        mvc.perform(post("/api/quality-issues/" + issueNo + "/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"disposition\":\"RELEASE\"}")).andExpect(status().isOk());

        JsonNode released = json(mvc.perform(get("/api/world/snapshot")));
        assertThat(released.get("recentVehicles"))
                .allSatisfy(car -> assertThat(car.get("recall").asBoolean()).isFalse());
        assertThat(released.get("openIssues")).isEmpty();
        mvc.perform(get("/api/recalls")).andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void SCRAP으로_닫은_이슈의_차는_recall이_유지된다() throws Exception {
        plan("DA1-STD", 1, "2026-12-02T18:00:00");
        produced("DA1-STD");
        String issueNo = json(mvc.perform(post("/api/quality-issues").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lotNo\":\"MTR-INIT-001\",\"source\":\"INSPECTION\",\"description\":\"소음\"}"))
                .andExpect(status().isCreated())).get("issueNo").asText();
        mvc.perform(post("/api/quality-issues/" + issueNo + "/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"disposition\":\"SCRAP\"}")).andExpect(status().isOk());

        JsonNode snapshot = json(mvc.perform(get("/api/world/snapshot")));
        assertThat(snapshot.get("recentVehicles").get(0).get("recall").asBoolean()).isTrue();
        assertThat(snapshot.get("openIssues")).isEmpty();
    }

    @Test
    void recentVehicles는_최근_21대만_늦게_만든_순으로_준다() throws Exception {
        // 22대분 부품(시드 2대분 + 20대분). 직물은 시드가 20대분이라 2대분만 더한다.
        stock("P-FAB", 4);
        stock("P-TIR", 80);
        stock("P-BLT", 1200);
        stock("P-FRM", 40);
        stock("P-PNL", 80);
        stock("P-MTR", 80);
        plan("DA1-STD", 22, "2026-12-02T18:00:00");
        List<String> vins = new ArrayList<>();
        for (int i = 0; i < 22; i++) {
            vins.add(produced("DA1-STD").get("vin").asText());
        }

        JsonNode snapshot = json(mvc.perform(get("/api/world/snapshot")));

        assertThat(snapshot.get("producedTotal").asInt()).isEqualTo(22);
        JsonNode recent = snapshot.get("recentVehicles");
        assertThat(recent).hasSize(21);
        assertThat(recent.get(0).get("vin").asText()).isEqualTo(vins.get(21));
        assertThat(recent.get(20).get("vin").asText()).isEqualTo(vins.get(1));
        // seq는 전체 생산 순번이다: 22번째 차가 22, 가장 오래된 것이 2. VIN의 순번과 같다
        assertThat(recent.get(0).get("seq").asInt()).isEqualTo(22);
        assertThat(recent.get(20).get("seq").asInt()).isEqualTo(2);
        assertThat(recent).allSatisfy(car -> assertThat(car.get("vin").asText())
                .endsWith("%06d".formatted(car.get("seq").asInt())));
    }

    @Test
    void 스냅샷의_suspects는_의심_LOT_조회와_같고_이슈를_등록하면_빠진다() throws Exception {
        plan("DA1-STD", 2, "2026-12-02T18:00:00");
        String first = produced("DA1-STD").get("vin").asText();
        String second = produced("DA1-STD").get("vin").asText();
        for (String vin : List.of(first, second, first)) {
            mvc.perform(post("/api/service-claims").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"vin\":\"%s\",\"itemCode\":\"P-MTR\",\"symptom\":\"창문 고장\"}".formatted(vin)))
                    .andExpect(status().isCreated());
        }

        JsonNode suspects = json(mvc.perform(get("/api/world/snapshot"))).get("suspects");
        JsonNode queried = json(mvc.perform(get("/api/quality/suspects")));

        assertThat(suspects).hasSize(1);
        assertThat(fields(suspects.get(0))).containsExactly("lotNo", "supplierCode", "claimCount");
        assertThat(suspects.get(0).get("lotNo").asText()).isEqualTo("MTR-INIT-001")
                .isEqualTo(queried.get(0).get("lotNo").asText());
        assertThat(suspects.get(0).get("supplierCode").asText()).isEqualTo("SUP-04");
        assertThat(suspects.get(0).get("claimCount").asInt()).isEqualTo(3)
                .isEqualTo(queried.get(0).get("claimCount").asInt());

        // 품질 이슈를 등록하면 의심 목록에서 빠진다(FR-QA-04)
        mvc.perform(post("/api/quality-issues").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lotNo\":\"MTR-INIT-001\",\"source\":\"SERVICE_CLAIM\",\"description\":\"클레임 3건\"}"))
                .andExpect(status().isCreated());
        assertThat(json(mvc.perform(get("/api/world/snapshot"))).get("suspects")).isEmpty();
    }

    // ---------- 공장 패널 ----------

    @Test
    void 공장_패널은_품목별_재고와_차_몇_대분인지를_준다() throws Exception {
        JsonNode factory = json(mvc.perform(get("/api/world/factory")).andExpect(status().isOk()));

        assertThat(fields(factory)).containsExactly("line", "items", "openOrders");
        assertThat(fields(factory.get("line"))).containsExactly("status", "reason", "changedAt");
        assertThat(factory.get("line").get("status").asText()).isEqualTo("RUNNING");
        assertThat(factory.get("openOrders")).isEmpty();

        // 시드 재고 ÷ 대당 소요량: 볼트 150÷60, 직물 40÷2(STD만), 프레임 6÷2, 가죽 2÷2(PRM만), 모터 10÷4, 패널 12÷4, 타이어 20÷4
        JsonNode items = factory.get("items");
        assertThat(fields(items.get(0))).containsExactly("itemCode", "name", "onHandQty", "vehiclesCovered");
        assertThat(items).extracting(item -> item.get("itemCode").asText())
                .containsExactly("P-BLT", "P-FAB", "P-FRM", "P-LEA", "P-MTR", "P-PNL", "P-TIR");
        assertThat(items).extracting(item -> item.get("onHandQty").asInt())
                .containsExactly(150, 40, 6, 2, 10, 12, 20);
        assertThat(items).extracting(item -> item.get("vehiclesCovered").asInt())
                .containsExactly(2, 20, 3, 1, 2, 3, 5);
        assertThat(items.get(4).get("name").asText()).isEqualTo("윈도 모터");
    }

    @Test
    void 차_몇_대분은_생산하면_줄어든다() throws Exception {
        plan("DA1-STD", 1, "2026-12-02T18:00:00");
        produced("DA1-STD");

        JsonNode items = json(mvc.perform(get("/api/world/factory"))).get("items");

        // 볼트 90÷60, 직물 38÷2, 프레임 4÷2, 가죽 2÷2, 모터 6÷4, 패널 8÷4, 타이어 16÷4
        assertThat(items).extracting(item -> item.get("vehiclesCovered").asInt())
                .containsExactly(1, 19, 2, 1, 1, 2, 4);
    }

    @Test
    void 공장_패널의_열린_발주는_받을_것이_남은_발주만_납기_순으로_준다() throws Exception {
        String created = order("P-MTR", 8, "2026-12-03T22:00:00");
        String sent = order("P-TIR", 4, "2026-12-02T22:00:00");
        mvc.perform(post("/api/purchase-orders/" + sent + "/send")).andExpect(status().isOk());
        String canceled = order("P-BLT", 60, "2026-12-02T10:00:00");
        mvc.perform(post("/api/purchase-orders/" + canceled + "/cancel")).andExpect(status().isOk());
        stock("P-PNL", 4);   // 전량 입고된 발주(RECEIVED)

        JsonNode orders = json(mvc.perform(get("/api/world/factory"))).get("openOrders");

        assertThat(orders).hasSize(2);
        assertThat(fields(orders.get(0))).containsExactly("poNo", "supplierCode", "itemCode", "qty", "receivedQty",
                "status", "needBy", "late");
        assertThat(orders.get(0).get("poNo").asText()).isEqualTo(sent);
        assertThat(orders.get(0).get("supplierCode").asText()).isEqualTo("SUP-05");
        assertThat(orders.get(0).get("itemCode").asText()).isEqualTo("P-TIR");
        assertThat(orders.get(0).get("qty").asInt()).isEqualTo(4);
        assertThat(orders.get(0).get("receivedQty").asInt()).isZero();
        assertThat(orders.get(0).get("status").asText()).isEqualTo("SENT");
        assertThat(orders.get(0).get("needBy").asText()).isEqualTo("2026-12-02T22:00:00");
        assertThat(orders.get(0).get("late").asBoolean()).isFalse();
        assertThat(orders.get(1).get("poNo").asText()).isEqualTo(created);
        assertThat(orders.get(1).get("status").asText()).isEqualTo("CREATED");
    }

    // ---------- 협력사 패널 ----------

    @Test
    void 협력사_패널_시드_상태() throws Exception {
        JsonNode panel = json(mvc.perform(get("/api/world/suppliers/SUP-04")).andExpect(status().isOk()));

        assertThat(fields(panel)).containsExactly("code", "name", "status", "deliveryCount", "lateCount",
                "recentLots", "notices");
        assertThat(panel.get("code").asText()).isEqualTo("SUP-04");
        assertThat(panel.get("name").asText()).isEqualTo("동아전장");
        assertThat(panel.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(panel.get("deliveryCount").asInt()).isZero();
        assertThat(panel.get("lateCount").asInt()).isZero();
        assertThat(panel.get("recentLots")).hasSize(1);   // 초기재고 LOT
        assertThat(panel.get("recentLots").get(0).get("lotNo").asText()).isEqualTo("MTR-INIT-001");
        assertThat(panel.get("notices")).isEmpty();
    }

    @Test
    void 협력사_패널은_납품_횟수와_지연_횟수와_최근_LOT_4개를_준다() throws Exception {
        List<String> lots = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            lots.add(stock("P-MTR", 4));   // 납품 5번, 모두 제때
        }
        // 납기(12-02 22:00)보다 늦게 오는 납품
        ship("P-MTR", 8, "DLV-SUP-04-0901", "2026-12-01T06:00:00", "2026-12-03T10:00:00");
        // 제때 출발했다가 지연 통보로 늦어진 납품
        ship("P-MTR", 8, "DLV-SUP-04-0902", "2026-12-01T06:00:00", "2026-12-01T22:00:00");
        mvc.perform(post("/api/deliveries/DLV-SUP-04-0902/delay").contentType(MediaType.APPLICATION_JSON)
                .content("{\"newEta\":\"2026-12-03T12:00:00\"}")).andExpect(status().isOk());
        // 다른 협력사의 납품은 세지 않는다
        stock("P-TIR", 4);

        JsonNode panel = json(mvc.perform(get("/api/world/suppliers/SUP-04")));

        assertThat(panel.get("deliveryCount").asInt()).isEqualTo(7);
        assertThat(panel.get("lateCount").asInt()).isEqualTo(2);
        JsonNode recentLots = panel.get("recentLots");
        assertThat(recentLots).hasSize(4);
        assertThat(fields(recentLots.get(0))).containsExactly("lotNo", "itemCode", "receivedQty", "remainingQty",
                "status", "receivedAt");
        assertThat(recentLots).extracting(lot -> lot.get("lotNo").asText())
                .containsExactly(lots.get(4), lots.get(3), lots.get(2), lots.get(1));
        assertThat(recentLots.get(0).get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(recentLots.get(0).get("receivedQty").asInt()).isEqualTo(4);
        assertThat(recentLots.get(0).get("remainingQty").asInt()).isEqualTo(4);
        assertThat(recentLots.get(0).get("status").asText()).isEqualTo("AVAILABLE");
        assertThat(recentLots.get(0).get("receivedAt").asText()).isEqualTo("2026-12-01T06:00:00");

        JsonNode tire = json(mvc.perform(get("/api/world/suppliers/SUP-05")));
        assertThat(tire.get("deliveryCount").asInt()).isEqualTo(1);
        assertThat(tire.get("lateCount").asInt()).isZero();
    }

    @Test
    void 협력사_패널의_통보는_최근_5건이고_상태를_함께_준다() throws Exception {
        for (int hour = 7; hour <= 12; hour++) {
            String type = hour % 2 == 1 ? "HALT" : "RESUME";
            mvc.perform(post("/api/suppliers/SUP-04/notices").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"%s\",\"fromAt\":\"2026-12-01T%02d:00:00\",\"message\":\"%d시 통보\"}"
                            .formatted(type, hour, hour))).andExpect(status().is2xxSuccessful());
        }
        mvc.perform(post("/api/suppliers/SUP-04/notices").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"type":"HALT","fromAt":"2026-12-01T13:00:00","toAt":"2026-12-02T13:00:00","message":"설비 점검"}
                        """)).andExpect(status().is2xxSuccessful());

        JsonNode panel = json(mvc.perform(get("/api/world/suppliers/SUP-04")));

        assertThat(panel.get("status").asText()).isEqualTo("HALTED");
        JsonNode notices = panel.get("notices");
        assertThat(notices).hasSize(5);
        assertThat(fields(notices.get(0))).containsExactly("type", "fromAt", "toAt", "message");
        assertThat(notices.get(0).get("type").asText()).isEqualTo("HALT");
        assertThat(notices.get(0).get("fromAt").asText()).isEqualTo("2026-12-01T13:00:00");
        assertThat(notices.get(0).get("toAt").asText()).isEqualTo("2026-12-02T13:00:00");
        assertThat(notices.get(0).get("message").asText()).isEqualTo("설비 점검");
        assertThat(notices.get(1).get("toAt").isNull()).isTrue();
        assertThat(notices).extracting(notice -> notice.get("fromAt").asText().substring(11, 13))
                .containsExactly("13", "12", "11", "10", "09");
    }

    @Test
    void 없는_협력사는_404() throws Exception {
        mvc.perform(get("/api/world/suppliers/SUP-99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // ---------- CORS (요구사항 6.1) ----------

    @Test
    void 허용한_출처의_조회에만_CORS_헤더를_준다() throws Exception {
        for (String path : List.of("/api/world/snapshot", "/api/world/factory", "/api/world/suppliers/SUP-04",
                "/api/recalls")) {
            mvc.perform(get(path).header("Origin", "http://localhost:5173"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
            mvc.perform(get(path).header("Origin", "http://evil.example"))
                    .andExpect(status().isForbidden())
                    .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        }
    }

    @Test
    void 쓰기와_그_밖의_API는_CORS로_열지_않는다() throws Exception {
        // 3D용 경로라도 GET이 아니면 사전 요청에서 거절한다.
        mvc.perform(options("/api/world/snapshot").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
        // 쓰기 API의 사전 요청: 허용 헤더가 없어 브라우저가 본 요청을 보내지 않는다.
        mvc.perform(options("/api/vehicles").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        // 다른 조회 API는 응답은 하지만 허용 헤더가 없어 브라우저가 결과를 읽지 못한다.
        mvc.perform(get("/api/items").header("Origin", "http://localhost:5173"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    // ---------- 도우미 ----------

    private String order(String itemCode, int qty, String needBy) throws Exception {
        return json(mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"%s\",\"qty\":%d,\"needBy\":\"%s\",\"urgent\":false}"
                        .formatted(itemCode, qty, needBy))).andExpect(status().isCreated())).get("poNo").asText();
    }

    /** 발주(납기 12-02 22:00) → 전송 → 확인 → 납품 등록까지. 입고는 하지 않는다(운송 중). */
    private void ship(String itemCode, int qty, String deliveryNo, String shippedAt, String eta) throws Exception {
        String poNo = order(itemCode, qty, "2026-12-02T22:00:00");
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/" + poNo + "/ack")).andExpect(status().isOk());
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryNo\":\"%s\",\"poNo\":\"%s\",\"qty\":%d,\"shippedAt\":\"%s\",\"eta\":\"%s\"}"
                                .formatted(deliveryNo, poNo, qty, shippedAt, eta)))
                .andExpect(status().isCreated());
    }

    private static List<String> fields(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
