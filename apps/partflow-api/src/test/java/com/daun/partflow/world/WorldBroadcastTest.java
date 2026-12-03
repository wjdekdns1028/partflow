package com.daun.partflow.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import com.daun.partflow.production.domain.ProductionEvents.LineResumed;
import com.daun.partflow.support.WorldClient;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * M6 완료 기준(요구사항 9.1): 입고 1건에 GOODS_RECEIVED를 정확히 1번 받고, 롤백된 요청은 이벤트 0개.
 * 실제 포트에 연결한 STOMP 클라이언트로 확인한다.
 */
class WorldBroadcastTest extends WorldIntegrationTest {

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate tx;

    @Test
    void 입고_1건에_GOODS_RECEIVED를_정확히_1번_받는다() throws Exception {
        String lotNo = stock("P-MTR", 8);

        List<JsonNode> received = world.drain("GOODS_RECEIVED");

        assertThat(received).hasSize(1);
        JsonNode event = received.get(0);
        assertThat(UUID.fromString(event.get("eventId").asText())).isNotNull();
        assertThat(event.get("simTime").asText()).isEqualTo("2026-12-01T06:00:00");
        assertThat(event.get("payload").get("lotNo").asText()).isEqualTo(lotNo);
        assertThat(event.get("payload").get("passQty").asInt()).isEqualTo(8);
    }

    @Test
    void 실패해_롤백된_입고_요청은_이벤트를_내지_않는다() throws Exception {
        String deliveryNo = shipped("P-MTR", 8);
        world.drain();   // 납품까지 나온 이벤트는 비운다

        // 합격 + 불합격이 납품 수량과 다르다 → 400, 입고 트랜잭션 롤백
        mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryNo\":\"%s\",\"passQty\":5,\"failQty\":0}".formatted(deliveryNo)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("QTY_MISMATCH"));

        assertThat(world.drain()).isEmpty();
        assertThat(count("goods_receipt")).isZero();
    }

    @Test
    void 이벤트를_낸_뒤_롤백하면_방송하지_않고_커밋하면_한_번_방송한다() throws Exception {
        // 이벤트 발행까지 간 뒤에 롤백되는 경우
        tx.executeWithoutResult(status -> {
            events.publishEvent(new LineResumed());
            status.setRollbackOnly();
        });
        assertThat(world.drain()).isEmpty();

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            events.publishEvent(new LineResumed());
            throw new IllegalStateException("업무 처리 실패");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(world.drain()).isEmpty();

        // 같은 이벤트라도 커밋되면 나간다
        tx.executeWithoutResult(status -> events.publishEvent(new LineResumed()));
        assertThat(world.drain()).singleElement()
                .satisfies(event -> assertThat(event.get("type").asText()).isEqualTo("LINE_RESUMED"));
    }

    @Test
    void 이벤트마다_eventId가_다르다() throws Exception {
        stock("P-MTR", 8);
        stock("P-TIR", 4);

        List<String> ids = world.drain().stream().map(event -> event.get("eventId").asText()).toList();

        assertThat(ids).hasSizeGreaterThanOrEqualTo(4).doesNotHaveDuplicates();
    }

    @Test
    void 구독자가_여럿이면_각자_한_번씩_받는다() throws Exception {
        try (WorldClient second = WorldClient.connect(port, messaging, objectMapper)) {
            stock("P-MTR", 8);

            assertThat(world.drain("GOODS_RECEIVED")).hasSize(1);
            assertThat(second.drain("GOODS_RECEIVED")).hasSize(1);
        }
    }

    @Test
    void 허용한_출처의_연결은_받고_다른_출처는_거절한다() throws Exception {
        try (WorldClient allowed = WorldClient.connect(port, "http://localhost:5173", messaging, objectMapper)) {
            stock("P-MTR", 8);
            assertThat(allowed.drain("GOODS_RECEIVED")).hasSize(1);
        }

        assertThatThrownBy(() -> WorldClient.connect(port, "http://evil.example", messaging, objectMapper))
                .hasMessageContaining("403");
    }

    /** 발주 → 전송 → 확인 → 납품까지. 납품 번호를 돌려준다. */
    private String shipped(String itemCode, int qty) throws Exception {
        String poNo = json(mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemCode\":\"%s\",\"qty\":%d,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"
                        .formatted(itemCode, qty))).andExpect(status().isCreated())).get("poNo").asText();
        mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/" + poNo + "/ack")).andExpect(status().isOk());
        String deliveryNo = "DLV-WORLD-0001";
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deliveryNo":"%s","poNo":"%s","qty":%d,"shippedAt":"2026-12-01T06:00:00","eta":"2026-12-01T06:00:00"}
                                """.formatted(deliveryNo, poNo, qty)))
                .andExpect(status().isCreated());
        return deliveryNo;
    }
}
