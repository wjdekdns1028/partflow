package com.daun.partflow.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.daun.partflow.production.domain.ProductionEvents.LineResumed;
import com.daun.partflow.production.domain.ProductionEvents.LineStopped;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * 요구사항 8.1 동시성: 같은 사양 생산 100건 동시 요청.
 * 기준: 재고 = LOT 잔량 합, 음수 재고 0건, 교착 0건(재고가 충분하면 100건 모두 성공).
 */
class ProductionConcurrencyTest extends ProductionIntegrationTest {

    static final int REQUESTS = 100;
    /** STD 차 1대에 들어가는 BUY 품목 수량 */
    static final Map<String, Integer> PER_CAR = Map.of(
            "P-TIR", 4, "P-BLT", 60, "P-FRM", 2, "P-FAB", 2, "P-PNL", 4, "P-MTR", 4);

    @Test
    void 같은_사양_생산_100건을_동시에_보내도_모두_성공하고_재고가_LOT_잔량_합과_같다() throws Exception {
        // 준비: 실제 발주·납품·입고 API로 100대분 재고를 쌓는다(시드 재고는 그대로 남는다).
        Map<String, Integer> before = new java.util.HashMap<>();
        for (Map.Entry<String, Integer> e : PER_CAR.entrySet()) {
            stock(e.getKey(), e.getValue() * REQUESTS);
            before.put(e.getKey(), onHand(e.getKey()));
        }
        String planNo = plan("DA1-STD", REQUESTS, "2026-12-03T22:00:00");

        List<Integer> statuses = fireTogether(REQUESTS, "{\"specCode\":\"DA1-STD\"}");

        // 1) 100건 모두 성공(201). 교착이 났다면 그 요청은 500으로 실패했을 것이다.
        assertThat(statuses).hasSize(REQUESTS).containsOnly(201);
        assertThat(count("vehicle")).isEqualTo(REQUESTS);

        // 2) 재고 = 생산 전 재고 − 100대분 = AVAILABLE LOT 잔량 합, 음수 없음
        PER_CAR.forEach((itemCode, perCar) ->
                assertThat(onHand(itemCode)).as(itemCode).isEqualTo(before.get(itemCode) - perCar * REQUESTS));
        assertStockInvariants();

        // 3) 같은 부품을 두 번 쓰지 않았다: 투입 기록의 합이 정확히 100대분이다.
        PER_CAR.forEach((itemCode, perCar) -> assertThat(jdbc.queryForObject("""
                SELECT SUM(lc.qty) FROM lot_consumption lc JOIN item i ON i.id = lc.item_id WHERE i.item_code = ?
                """, Integer.class, itemCode)).as(itemCode + " 투입 합").isEqualTo(perCar * REQUESTS));
        // 차마다 볼트는 정확히 60개다(LOT이 섞여도 합은 같다).
        assertThat(count("""
                (SELECT lc.vehicle_id FROM lot_consumption lc JOIN item i ON i.id = lc.item_id
                 WHERE i.item_code = 'P-BLT' GROUP BY lc.vehicle_id HAVING SUM(lc.qty) <> 60) t
                """)).isZero();
        // 재고 이력(ISSUE)의 합도 같다.
        assertThat(jdbc.queryForObject("""
                SELECT -SUM(tx.qty) FROM inventory_tx tx JOIN item i ON i.id = tx.item_id
                WHERE tx.tx_type = 'ISSUE' AND i.item_code = 'P-BLT'
                """, Integer.class)).isEqualTo(60 * REQUESTS);

        // 4) VIN이 겹치지 않고 1번부터 100번까지 빠짐없이 나왔다.
        assertThat(count("(SELECT DISTINCT vin FROM vehicle) t")).isEqualTo(REQUESTS);
        assertThat(jdbc.queryForObject("SELECT MIN(vin) FROM vehicle", String.class)).isEqualTo("KDA1S000001");
        assertThat(jdbc.queryForObject("SELECT MAX(vin) FROM vehicle", String.class)).isEqualTo("KDA1S000100");

        // 5) 계획 수량을 넘기지 않고 정확히 채웠다.
        assertThat(jdbc.queryForMap("SELECT produced_qty, status FROM production_plan WHERE plan_no = ?", planNo))
                .containsEntry("produced_qty", REQUESTS).containsEntry("status", "DONE");

        // 6) 선입선출: 먼저 있던 INIT LOT부터 다 썼다.
        assertThat(count("lot l JOIN item i ON i.id = l.item_id WHERE l.lot_no LIKE '%-INIT-001' "
                + "AND i.item_code IN ('P-TIR','P-BLT','P-FRM','P-FAB','P-PNL','P-MTR') AND l.status <> 'DEPLETED'"))
                .isZero();
        assertThat(lineStatus()).isEqualTo("RUNNING");
    }

    @Test
    void 재고가_60대분뿐일_때_100건을_보내면_60건만_성공하고_재고가_음수가_되지_않는다() throws Exception {
        // 모터만 60대분(240개)으로 맞추고 나머지는 넉넉히 쌓는다. 시드 모터는 10개.
        for (Map.Entry<String, Integer> e : PER_CAR.entrySet()) {
            if (!e.getKey().equals("P-MTR")) {
                stock(e.getKey(), e.getValue() * REQUESTS);
            }
        }
        stock("P-MTR", 230);
        assertThat(onHand("P-MTR")).isEqualTo(240);
        String planNo = plan("DA1-STD", REQUESTS, "2026-12-03T22:00:00");

        // specCode 없이 보낸다(시뮬레이터의 생산 라인과 같은 호출).
        List<Integer> statuses = fireTogether(REQUESTS, null);

        // 정확히 60건 성공, 40건은 부품 부족(409). 다른 실패(교착 등)는 없다.
        assertThat(statuses).filteredOn(s -> s == 201).hasSize(60);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(40);
        assertThat(count("vehicle")).isEqualTo(60);
        assertThat(onHand("P-MTR")).isZero();
        assertStockInvariants();
        assertThat(jdbc.queryForObject("SELECT produced_qty FROM production_plan WHERE plan_no = ?", Integer.class, planNo))
                .isEqualTo(60);
        // 실패한 40건은 아무것도 남기지 않았다: 볼트 투입 합은 60대분이다.
        assertThat(jdbc.queryForObject("""
                SELECT SUM(lc.qty) FROM lot_consumption lc JOIN item i ON i.id = lc.item_id WHERE i.item_code = 'P-BLT'
                """, Integer.class)).isEqualTo(60 * 60);
        // 라인은 정지했고, 40건이 실패했어도 LINE_STOPPED는 한 번만 나갔다.
        assertThat(lineStatus()).isEqualTo("STOPPED");
        assertThat(eventCollector.of(LineStopped.class)).hasSize(1);
        assertThat(eventCollector.of(LineResumed.class)).isEmpty();
    }

    /** 요청 수만큼 스레드를 만들고, 모두 준비된 뒤 한꺼번에 POST /api/vehicles를 보낸다. */
    private List<Integer> fireTogether(int requests, String body) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        CountDownLatch ready = new CountDownLatch(requests);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                Callable<Integer> call = () -> {
                    ready.countDown();
                    start.await();
                    var request = body == null ? post("/api/vehicles")
                            : post("/api/vehicles").contentType(MediaType.APPLICATION_JSON).content(body);
                    return mvc.perform(request).andReturn().getResponse().getStatus();
                };
                futures.add(pool.submit(call));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(180, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }
}
