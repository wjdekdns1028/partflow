package com.daun.partflow.receiving;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.support.CommittingIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * 요구사항 8.1 동시성: 같은 품목 입고 100건 동시 요청.
 * 기준: 100건 모두 성공, 재고 = LOT 잔량 합, 음수 재고 0건, 교착 0건.
 *
 * <p>테스트 트랜잭션 없이 실제로 커밋한다. 요청마다 다른 스레드와 다른 DB 연결을 쓴다.
 */
class GoodsReceiptConcurrencyTest extends CommittingIntegrationTest {

    static final int REQUESTS = 100;
    static final int INITIAL_STOCK = 10;   // 모터(P-MTR) 시드 재고

    @Test
    void 같은_품목_입고_100건을_동시에_보내도_모두_성공하고_재고가_LOT_잔량_합과_같다() throws Exception {
        // 준비: 한 발주에 운송 중 납품은 1건이라, 발주 100건 → 전송 → 확인 → 납품 100건을 만든다.
        // 수량은 건마다 다르게(1~10개), 10건에 1건은 불합격 1개를 섞는다.
        int expectedPass = 0;
        int lotsExpected = 0;
        List<String> bodies = new ArrayList<>();
        for (int i = 1; i <= REQUESTS; i++) {
            int qty = (i % 10) + 1;
            int fail = (i % 10 == 0) ? 1 : 0;
            int pass = qty - fail;
            String poNo = "PO-261201-%04d".formatted(i);
            String deliveryNo = "DLV-SUP-04-%04d".formatted(i);
            mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"itemCode\":\"P-MTR\",\"qty\":%d,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"
                                    .formatted(qty)))
                    .andExpect(status().isCreated());
            mvc.perform(post("/api/purchase-orders/" + poNo + "/send")).andExpect(status().isOk());
            mvc.perform(post("/api/purchase-orders/" + poNo + "/ack")).andExpect(status().isOk());
            mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"deliveryNo":"%s","poNo":"%s","qty":%d,"shippedAt":"2026-12-02T09:00:00","eta":"2026-12-02T14:00:00"}
                                    """.formatted(deliveryNo, poNo, qty)))
                    .andExpect(status().isCreated());
            bodies.add("{\"deliveryNo\":\"%s\",\"passQty\":%d,\"failQty\":%d}".formatted(deliveryNo, pass, fail));
            expectedPass += pass;
            if (pass > 0) {
                lotsExpected++;
            }
        }
        assertThat(count("delivery WHERE status = 'IN_TRANSIT'")).isEqualTo(REQUESTS);

        // 실행: 100개 스레드가 출발 신호를 기다렸다가 한꺼번에 입고를 보낸다.
        List<Integer> statuses = fireTogether(bodies);

        // 1) 100건 모두 성공(201). 교착이 났다면 그 요청은 500으로 실패했을 것이다.
        assertThat(statuses).hasSize(REQUESTS).containsOnly(201);
        assertThat(count("goods_receipt")).isEqualTo(REQUESTS);
        assertThat(count("delivery WHERE status = 'ARRIVED'")).isEqualTo(REQUESTS);

        // 2) 재고 = 시드 재고 + 합격 수량 합 = 그 품목의 AVAILABLE LOT 잔량 합
        int onHand = jdbc.queryForObject("""
                SELECT inv.on_hand_qty FROM inventory inv JOIN item i ON i.id = inv.item_id WHERE i.item_code = 'P-MTR'
                """, Integer.class);
        int lotRemaining = jdbc.queryForObject("""
                SELECT COALESCE(SUM(l.remaining_qty), 0) FROM lot l JOIN item i ON i.id = l.item_id
                WHERE i.item_code = 'P-MTR' AND l.status = 'AVAILABLE'
                """, Integer.class);
        assertThat(onHand).isEqualTo(INITIAL_STOCK + expectedPass);
        assertThat(onHand).isEqualTo(lotRemaining);
        // 다른 품목까지 포함해 재고와 LOT 잔량 합이 어긋난 품목이 없다.
        assertThat(count("""
                inventory inv WHERE inv.on_hand_qty <> (SELECT COALESCE(SUM(l.remaining_qty), 0) FROM lot l
                                                        WHERE l.item_id = inv.item_id AND l.status = 'AVAILABLE')
                """)).isZero();

        // 3) 음수 재고 0건
        assertThat(count("inventory WHERE on_hand_qty < 0")).isZero();
        assertThat(count("lot WHERE remaining_qty < 0")).isZero();

        // 4) 번호가 겹치지 않았다: 입고 번호 100개, LOT 번호는 합격이 있는 건마다 하나씩
        assertThat(count("(SELECT DISTINCT gr_no FROM goods_receipt) t")).isEqualTo(REQUESTS);
        assertThat(count("lot WHERE lot_no LIKE 'MTR-2612%'")).isEqualTo(lotsExpected);
        assertThat(jdbc.queryForObject("SELECT MAX(lot_no) FROM lot WHERE lot_no LIKE 'MTR-2612%'", String.class))
                .isEqualTo("MTR-261201-%03d".formatted(lotsExpected));
        // 5) 재고 이력은 합격이 있는 건마다 한 줄이고, 합이 늘어난 재고와 같다.
        assertThat(count("inventory_tx WHERE ref_type = 'GR'")).isEqualTo(lotsExpected);
        assertThat(jdbc.queryForObject("SELECT SUM(qty) FROM inventory_tx WHERE ref_type = 'GR'", Integer.class))
                .isEqualTo(expectedPass);
        // 6) 입고 직후 재고(on_hand_after)가 건마다 다르다: 줄을 서서 하나씩 처리됐다는 뜻이다.
        assertThat(count("(SELECT DISTINCT on_hand_after FROM goods_receipt WHERE pass_qty > 0) t"))
                .isEqualTo(lotsExpected);
        assertThat(jdbc.queryForObject("SELECT MAX(on_hand_after) FROM goods_receipt", Integer.class))
                .isEqualTo(INITIAL_STOCK + expectedPass);
    }

    @Test
    void 같은_deliveryNo의_입고가_동시에_10건_와도_한_번만_처리된다() throws Exception {
        mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemCode\":\"P-MTR\",\"qty\":58,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/purchase-orders/PO-261201-0001/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/PO-261201-0001/ack")).andExpect(status().isOk());
        mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deliveryNo":"DLV-SUP-04-0001","poNo":"PO-261201-0001","qty":58,
                                 "shippedAt":"2026-12-02T09:00:00","eta":"2026-12-02T14:00:00"}
                                """))
                .andExpect(status().isCreated());
        List<String> same = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            same.add("{\"deliveryNo\":\"DLV-SUP-04-0001\",\"passQty\":56,\"failQty\":2}");
        }

        List<Integer> statuses = fireTogether(same);

        // 정확히 한 건만 새로 처리(201)되고 나머지는 기존 입고를 돌려받는다(200).
        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 200).hasSize(9);
        assertThat(count("goods_receipt")).isEqualTo(1);
        assertThat(count("lot WHERE lot_no LIKE 'MTR-2612%'")).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT inv.on_hand_qty FROM inventory inv JOIN item i ON i.id = inv.item_id WHERE i.item_code = 'P-MTR'
                """, Integer.class)).isEqualTo(INITIAL_STOCK + 56);
    }

    /** 요청 수만큼 스레드를 만들고, 모두 준비된 뒤 한꺼번에 보낸다. 응답 상태 코드를 돌려준다. */
    private List<Integer> fireTogether(List<String> bodies) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(bodies.size());
        CountDownLatch ready = new CountDownLatch(bodies.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (String body : bodies) {
                Callable<Integer> call = () -> {
                    ready.countDown();
                    start.await();
                    return mvc.perform(post("/api/goods-receipts").contentType(MediaType.APPLICATION_JSON)
                            .content(body)).andReturn().getResponse().getStatus();
                };
                futures.add(pool.submit(call));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(120, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private int count(String tableAndWhere) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + tableAndWhere, Integer.class);
    }
}
