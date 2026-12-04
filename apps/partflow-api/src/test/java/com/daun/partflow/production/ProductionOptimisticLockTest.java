package com.daun.partflow.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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
import org.springframework.test.context.TestPropertySource;

/**
 * 요구사항 8.2의 비교용 락 전략: partflow.inventory.lock-strategy=optimistic.
 * 같은 재고를 동시에 바꾸려는 요청은 한쪽만 성공하고 나머지는 503(LOCK_CONFLICT)으로 롤백된다.
 * 실패가 있어도 재고 = LOT 잔량 합이고, 만든 차의 수는 성공한 요청 수와 같다.
 */
@TestPropertySource(properties = "partflow.inventory.lock-strategy=optimistic")
class ProductionOptimisticLockTest extends ProductionIntegrationTest {

    static final int REQUESTS = 20;
    static final Map<String, Integer> PER_CAR = Map.of(
            "P-TIR", 4, "P-BLT", 60, "P-FRM", 2, "P-FAB", 2, "P-PNL", 4, "P-MTR", 4);

    @Test
    void 동시_생산_20건은_201이나_503이고_성공한_만큼만_재고가_줄어든다() throws Exception {
        Map<String, Integer> before = new java.util.HashMap<>();
        for (Map.Entry<String, Integer> e : PER_CAR.entrySet()) {
            stock(e.getKey(), e.getValue() * REQUESTS);
            before.put(e.getKey(), onHand(e.getKey()));
        }
        plan("DA1-STD", REQUESTS, "2026-12-03T22:00:00");

        List<Integer> statuses = fireTogether(REQUESTS);

        long succeeded = statuses.stream().filter(s -> s == 201).count();
        assertThat(statuses).hasSize(REQUESTS).allMatch(s -> s == 201 || s == 503);
        assertThat(succeeded).isPositive();
        assertThat(count("vehicle")).isEqualTo((int) succeeded);
        PER_CAR.forEach((itemCode, perCar) -> assertThat(onHand(itemCode)).as(itemCode)
                .isEqualTo(before.get(itemCode) - perCar * (int) succeeded));
        assertStockInvariants();
        // 실패한 요청은 흔적을 남기지 않았다: 투입 기록도 성공한 차의 것뿐이다
        assertThat(jdbc.queryForObject("""
                SELECT COALESCE(SUM(lc.qty), 0) FROM lot_consumption lc JOIN item i ON i.id = lc.item_id
                WHERE i.item_code = 'P-BLT'
                """, Integer.class)).isEqualTo(60 * (int) succeeded);

        // 혼자 보내면 성공한다(다시 시도하면 된다)
        produced("DA1-STD");
    }

    private List<Integer> fireTogether(int requests) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        CountDownLatch ready = new CountDownLatch(requests);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                Callable<Integer> call = () -> {
                    ready.countDown();
                    start.await();
                    return mvc.perform(post("/api/vehicles").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"specCode\":\"DA1-STD\"}")).andReturn().getResponse().getStatus();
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
