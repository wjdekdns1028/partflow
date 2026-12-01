package com.daun.partflow.purchase;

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
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.http.MediaType;

/**
 * FR-DLV-01 멱등: 같은 deliveryNo의 납품 등록이 동시에 여러 건 와도 한 번만 등록되고,
 * 나머지는 기존 건을 200으로 돌려받아야 한다(시뮬레이터가 재시도할 때 생길 수 있다).
 */
class DeliveryConcurrencyTest extends CommittingIntegrationTest {

    @RepeatedTest(5)
    void 같은_deliveryNo의_납품_등록이_동시에_10건_와도_한_번만_등록되고_나머지는_200이다() throws Exception {
        mvc.perform(post("/api/purchase-orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemCode\":\"P-MTR\",\"qty\":58,\"needBy\":\"2026-12-02T22:00:00\",\"urgent\":false}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/purchase-orders/PO-261201-0001/send")).andExpect(status().isOk());
        mvc.perform(post("/api/purchase-orders/PO-261201-0001/ack")).andExpect(status().isOk());
        String body = """
                {"deliveryNo":"DLV-SUP-04-0001","poNo":"PO-261201-0001","qty":58,
                 "shippedAt":"2026-12-02T09:00:00","eta":"2026-12-02T14:00:00"}
                """;

        List<Integer> statuses = fireTogether(10, body);

        assertThat(statuses).as("응답 상태 코드").filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).as("응답 상태 코드").filteredOn(s -> s == 200).hasSize(9);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM purchase_order WHERE po_no = 'PO-261201-0001'", String.class))
                .isEqualTo("SHIPPED");
    }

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
                    return mvc.perform(post("/api/deliveries").contentType(MediaType.APPLICATION_JSON).content(body))
                            .andReturn().getResponse().getStatus();
                };
                futures.add(pool.submit(call));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(60, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }
}
