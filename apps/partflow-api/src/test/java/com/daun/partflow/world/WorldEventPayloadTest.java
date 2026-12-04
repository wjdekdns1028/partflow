package com.daun.partflow.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 요구사항 6.5: 이벤트마다 payload의 필드가 표와 같은지 확인한다(ERP 두 종은 WorldErpEventTest).
 * 모두 실제 API를 불러 이벤트를 일으키고, STOMP 클라이언트가 받은 JSON을 본다.
 */
class WorldEventPayloadTest extends WorldIntegrationTest {

    @Test
    void CLOCK() throws Exception {
        mvc.perform(post("/api/sim/clock").contentType(MediaType.APPLICATION_JSON)
                .content("{\"simTime\":\"2026-12-01T07:00:00\",\"speed\":5}")).andExpect(status().isOk());

        JsonNode event = only("CLOCK");
        assertThat(event.get("simTime").asText()).isEqualTo("2026-12-01T07:00:00");
        JsonNode payload = event.get("payload");
        assertThat(fields(payload)).containsExactly("simTime", "speed");
        assertThat(payload.get("simTime").asText()).isEqualTo("2026-12-01T07:00:00");
        assertThat(payload.get("speed").asInt()).isEqualTo(5);
    }

    @Test
    void KPI() throws Exception {
        mvc.perform(post("/api/sim/kpi").contentType(MediaType.APPLICATION_JSON).content("""
                {"mode":"PARTFLOW","seed":42,"revenue":640000000,"lineStopHours":1.5,
                 "avgInventoryValue":51000000,"recallCount":3,"profit":88000000}
                """)).andExpect(status().isNoContent());

        JsonNode payload = only("KPI").get("payload");
        assertThat(fields(payload)).containsExactly("mode", "seed", "revenue", "lineStopHours", "avgInventoryValue",
                "recallCount", "profit");
        assertThat(payload.get("mode").asText()).isEqualTo("PARTFLOW");
        assertThat(payload.get("seed").asInt()).isEqualTo(42);
        assertThat(payload.get("revenue").asLong()).isEqualTo(640_000_000L);
        assertThat(payload.get("lineStopHours").asDouble()).isEqualTo(1.5);
        assertThat(payload.get("avgInventoryValue").asLong()).isEqualTo(51_000_000L);
        assertThat(payload.get("recallCount").asInt()).isEqualTo(3);
        assertThat(payload.get("profit").asLong()).isEqualTo(88_000_000L);
    }

    @Test
    void X_Sim_Time_헤더로_시계가_전진할_때는_CLOCK을_내지_않는다() throws Exception {
        mvc.perform(post("/api/production-plans").header("X-Sim-Time", "2026-12-01T08:00:00")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"specCode\":\"DA1-STD\",\"qty\":1,\"dueAt\":\"2026-12-02T18:00:00\"}"))
                .andExpect(status().isCreated());

        assertThat(world.drain()).isEmpty();
    }

    @Test
    void PO_SENT_TRUCK_DEPARTED_DELIVERY_DELAYED_GOODS_RECEIVED() throws Exception {
        // 발주 → 전송
        String poNo = json(mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"P-MTR\",\"qty\":8,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"))
                .andExpect(status().isCreated())).get("poNo").asText();
        assertThat(world.drain()).as("CREATED 발주는 이벤트가 없다").isEmpty();
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());

        JsonNode poSent = only("PO_SENT").get("payload");
        assertThat(fields(poSent)).containsExactly("poNo", "supplierCode", "itemCode", "qty", "needBy");
        assertThat(poSent.get("poNo").asText()).isEqualTo(poNo);
        assertThat(poSent.get("supplierCode").asText()).isEqualTo("SUP-04");
        assertThat(poSent.get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(poSent.get("qty").asInt()).isEqualTo(8);
        assertThat(poSent.get("needBy").asText()).isEqualTo("2026-12-02T22:00:00");

        // 확인(이벤트 없음) → 납품
        mvc.perform(post("/api/purchase-orders/" + poNo + "/ack")).andExpect(status().isOk());
        assertThat(world.drain()).as("협력사 확인은 이벤트가 없다").isEmpty();
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deliveryNo":"DLV-SUP-04-0001","poNo":"%s","qty":8,"shippedAt":"2026-12-01T06:00:00","eta":"2026-12-01T22:00:00"}
                                """.formatted(poNo)))
                .andExpect(status().isCreated());

        JsonNode departed = only("TRUCK_DEPARTED").get("payload");
        assertThat(fields(departed)).containsExactly("deliveryNo", "supplierCode", "itemCode", "qty", "shippedAt",
                "eta", "late");
        assertThat(departed.get("deliveryNo").asText()).isEqualTo("DLV-SUP-04-0001");
        assertThat(departed.get("supplierCode").asText()).isEqualTo("SUP-04");
        assertThat(departed.get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(departed.get("qty").asInt()).isEqualTo(8);
        assertThat(departed.get("shippedAt").asText()).isEqualTo("2026-12-01T06:00:00");
        assertThat(departed.get("eta").asText()).isEqualTo("2026-12-01T22:00:00");
        assertThat(departed.get("late").asBoolean()).isFalse();

        // 지연 통보: 납기(12-02 22:00)보다 늦어진다
        mvc.perform(post("/api/deliveries/DLV-SUP-04-0001/delay").contentType(MediaType.APPLICATION_JSON)
                .content("{\"newEta\":\"2026-12-03T10:00:00\"}")).andExpect(status().isOk());

        JsonNode delayed = only("DELIVERY_DELAYED").get("payload");
        assertThat(fields(delayed)).containsExactly("deliveryNo", "eta", "late");
        assertThat(delayed.get("deliveryNo").asText()).isEqualTo("DLV-SUP-04-0001");
        assertThat(delayed.get("eta").asText()).isEqualTo("2026-12-03T10:00:00");
        assertThat(delayed.get("late").asBoolean()).isTrue();

        // 입고: 합격 6, 불합격 2. 모터 시드 재고 10 → 16
        JsonNode gr = json(mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"deliveryNo\":\"DLV-SUP-04-0001\",\"passQty\":6,\"failQty\":2}"))
                .andExpect(status().isCreated()));

        JsonNode received = only("GOODS_RECEIVED").get("payload");
        assertThat(fields(received)).containsExactly("grNo", "deliveryNo", "lotNo", "itemCode", "passQty", "failQty",
                "onHandQty");
        assertThat(received.get("grNo").asText()).isEqualTo(gr.get("grNo").asText());
        assertThat(received.get("deliveryNo").asText()).isEqualTo("DLV-SUP-04-0001");
        assertThat(received.get("lotNo").asText()).isEqualTo(gr.get("lotNo").asText());
        assertThat(received.get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(received.get("passQty").asInt()).isEqualTo(6);
        assertThat(received.get("failQty").asInt()).isEqualTo(2);
        assertThat(received.get("onHandQty").asInt()).isEqualTo(16).isEqualTo(onHand("P-MTR"));
    }

    @Test
    void CAR_PRODUCED() throws Exception {
        String planNo = plan("DA1-STD", 1, "2026-12-02T18:00:00");
        JsonNode car = produced("DA1-STD");

        JsonNode payload = only("CAR_PRODUCED").get("payload");
        assertThat(fields(payload)).containsExactly("vin", "seq", "specCode", "planNo", "producedAt", "recall");
        assertThat(payload.get("seq").asInt()).isEqualTo(1);
        assertThat(payload.get("vin").asText()).isEqualTo(car.get("vin").asText());
        assertThat(payload.get("specCode").asText()).isEqualTo("DA1-STD");
        assertThat(payload.get("planNo").asText()).isEqualTo(planNo);
        assertThat(payload.get("producedAt").asText()).isEqualTo("2026-12-01T06:00:00");
        assertThat(payload.get("recall").asBoolean()).isFalse();
    }

    @Test
    void LINE_STOPPED는_한_번만_나가고_생산에_성공하면_LINE_RESUMED가_나간다() throws Exception {
        // 시드 재고로는 STD 2대까지. 3대째는 볼트(60 필요, 30 남음)와 모터(4 필요, 2 남음)가 모자란다.
        plan("DA1-STD", 4, "2026-12-02T18:00:00");
        produced(null);
        produced(null);
        world.drain();

        produce(null).andExpect(status().isConflict());

        JsonNode stopped = only("LINE_STOPPED").get("payload");
        assertThat(fields(stopped)).containsExactly("reason", "missing");
        assertThat(stopped.get("reason").asText()).contains("P-BLT", "P-MTR");
        assertThat(stopped.get("missing")).hasSize(2);
        JsonNode bolt = stopped.get("missing").get(0);
        assertThat(fields(bolt)).containsExactly("itemCode", "required", "available");
        assertThat(bolt.get("itemCode").asText()).isEqualTo("P-BLT");
        assertThat(bolt.get("required").asInt()).isEqualTo(60);
        assertThat(bolt.get("available").asInt()).isEqualTo(30);
        JsonNode motor = stopped.get("missing").get(1);
        assertThat(motor.get("itemCode").asText()).isEqualTo("P-MTR");
        assertThat(motor.get("required").asInt()).isEqualTo(4);
        assertThat(motor.get("available").asInt()).isEqualTo(2);

        // 이미 정지 상태에서 또 실패해도 다시 내지 않는다.
        produce(null).andExpect(status().isConflict());
        assertThat(world.drain()).isEmpty();

        // 부품을 채우고 생산하면 재개
        stock("P-BLT", 60);
        stock("P-MTR", 4);
        world.drain();
        produced(null);

        List<JsonNode> events = world.drain();
        assertThat(events).extracting(event -> event.get("type").asText())
                .containsExactlyInAnyOrder("LINE_RESUMED", "CAR_PRODUCED");
        JsonNode resumed = events.stream().filter(event -> "LINE_RESUMED".equals(event.get("type").asText()))
                .findFirst().orElseThrow();
        assertThat(resumed.get("payload").isObject()).isTrue();
        assertThat(resumed.get("payload")).isEmpty();
    }

    @Test
    void QUALITY_ISSUE와_QUALITY_ISSUE_CLOSED() throws Exception {
        plan("DA1-STD", 1, "2026-12-02T18:00:00");
        String vin = produced("DA1-STD").get("vin").asText();   // 모터는 MTR-INIT-001에서 나간다
        world.drain();

        String issueNo = json(mvc.perform(post("/api/quality-issues").contentType(MediaType.APPLICATION_JSON)
                .content("{\"lotNo\":\"MTR-INIT-001\",\"source\":\"INSPECTION\",\"description\":\"소음\"}"))
                .andExpect(status().isCreated())).get("issueNo").asText();

        JsonNode opened = only("QUALITY_ISSUE").get("payload");
        assertThat(fields(opened)).containsExactly("issueNo", "lotNo", "supplierCode", "source", "affectedCount",
                "affectedVins");
        assertThat(opened.get("issueNo").asText()).isEqualTo(issueNo);
        assertThat(opened.get("lotNo").asText()).isEqualTo("MTR-INIT-001");
        assertThat(opened.get("source").asText()).isEqualTo("INSPECTION");
        assertThat(opened.get("affectedCount").asInt()).isEqualTo(1);
        assertThat(opened.get("affectedVins")).hasSize(1);
        assertThat(opened.get("affectedVins").get(0).asText()).isEqualTo(vin);

        mvc.perform(post("/api/quality-issues/" + issueNo + "/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"disposition\":\"SCRAP\"}")).andExpect(status().isOk());

        JsonNode closed = only("QUALITY_ISSUE_CLOSED").get("payload");
        assertThat(fields(closed)).containsExactly("issueNo", "lotNo", "disposition", "affectedVins");
        assertThat(closed.get("issueNo").asText()).isEqualTo(issueNo);
        assertThat(closed.get("lotNo").asText()).isEqualTo("MTR-INIT-001");
        assertThat(closed.get("disposition").asText()).isEqualTo("SCRAP");
        assertThat(closed.get("affectedVins").get(0).asText()).isEqualTo(vin);
    }

    @Test
    void QUALITY_SUSPECT는_같은_LOT의_클레임이_3건이_될_때_나간다() throws Exception {
        plan("DA1-STD", 1, "2026-12-02T18:00:00");
        String vin = produced("DA1-STD").get("vin").asText();
        world.drain();

        claim(vin).andExpect(status().isCreated());
        claim(vin).andExpect(status().isCreated());
        assertThat(world.drain()).as("2건까지는 이벤트가 없다").isEmpty();
        claim(vin).andExpect(status().isCreated());

        JsonNode payload = only("QUALITY_SUSPECT").get("payload");
        assertThat(fields(payload)).containsExactly("lotNo", "supplierCode", "claimCount");
        assertThat(payload.get("lotNo").asText()).isEqualTo("MTR-INIT-001");
        assertThat(payload.get("claimCount").asInt()).isEqualTo(3);
    }

    @Test
    void SUPPLIER_NOTICE() throws Exception {
        mvc.perform(post("/api/suppliers/SUP-04/notices").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"type":"HALT","fromAt":"2026-12-01T09:00:00","toAt":"2026-12-02T09:00:00","message":"설비 점검"}
                        """)).andExpect(status().is2xxSuccessful());

        JsonNode halt = only("SUPPLIER_NOTICE").get("payload");
        assertThat(fields(halt)).containsExactly("supplierCode", "type", "fromAt", "toAt");
        assertThat(halt.get("supplierCode").asText()).isEqualTo("SUP-04");
        assertThat(halt.get("type").asText()).isEqualTo("HALT");
        assertThat(halt.get("fromAt").asText()).isEqualTo("2026-12-01T09:00:00");
        assertThat(halt.get("toAt").asText()).isEqualTo("2026-12-02T09:00:00");

        // toAt 없는 통보는 null로 나간다(필드는 그대로 있다).
        mvc.perform(post("/api/suppliers/SUP-04/notices").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"RESUME\",\"fromAt\":\"2026-12-01T12:00:00\"}"))
                .andExpect(status().is2xxSuccessful());

        JsonNode resume = only("SUPPLIER_NOTICE").get("payload");
        assertThat(fields(resume)).containsExactly("supplierCode", "type", "fromAt", "toAt");
        assertThat(resume.get("type").asText()).isEqualTo("RESUME");
        assertThat(resume.get("toAt").isNull()).isTrue();
    }

    // ---------- 도우미 ----------

    private ResultActions claim(String vin) throws Exception {
        return mvc.perform(post("/api/service-claims").contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"itemCode\":\"P-MTR\",\"symptom\":\"창문 고장\"}".formatted(vin)));
    }

    /** 지금까지 온 이벤트 중 그 종류가 정확히 하나여야 한다. */
    private JsonNode only(String type) throws InterruptedException {
        List<JsonNode> events = world.drain(type);
        assertThat(events).as(type + " 이벤트 수").hasSize(1);
        return events.get(0);
    }

    private static List<String> fields(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
