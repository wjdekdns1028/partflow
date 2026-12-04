package com.daun.partflow.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daun.partflow.production.ProductionIntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;

/** 요구사항 8.3: Prometheus 지표 다섯 개와 요청별 traceId. */
@AutoConfigureObservability
class ObservabilityTest extends ProductionIntegrationTest {

    static final Map<String, Integer> PER_CAR = Map.of(
            "P-TIR", 4, "P-BLT", 60, "P-FRM", 2, "P-FAB", 2, "P-PNL", 4, "P-MTR", 4);

    @Autowired
    MeterRegistry registry;

    private String scrape() throws Exception {
        return mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static double value(String scraped, String metric) {
        return scraped.lines().filter(line -> line.startsWith(metric + "{") || line.startsWith(metric + " "))
                .mapToDouble(line -> Double.parseDouble(line.substring(line.lastIndexOf(' ') + 1))).sum();
    }

    @Test
    void 지표_다섯_개가_Prometheus_형식으로_나온다() throws Exception {
        String scraped = scrape();

        assertThat(scraped).contains("partflow_mrp_duration_seconds_count", "partflow_outbox_pending",
                "partflow_outbox_failed", "partflow_vehicles_produced_total", "partflow_line_stopped");
        assertThat(value(scraped, "partflow_line_stopped")).isZero();
        assertThat(value(scraped, "partflow_outbox_pending")).isZero();
    }

    @Test
    void 생산_대수는_성공한_생산만_센다() throws Exception {
        for (Map.Entry<String, Integer> e : PER_CAR.entrySet()) {
            stock(e.getKey(), e.getValue());
        }
        plan("DA1-STD", 1, "2026-12-03T22:00:00");
        double before = registry.counter("partflow.vehicles.produced").count();

        produced("DA1-STD");
        // 계획이 다 찼다: 이 생산은 실패하고 롤백된다
        produce("DA1-STD").andExpect(status().is4xxClientError());

        assertThat(registry.counter("partflow.vehicles.produced").count()).isEqualTo(before + 1);
        assertThat(value(scrape(), "partflow_vehicles_produced_total")).isEqualTo(before + 1);
    }

    @Test
    void 라인이_멈추면_1_전표가_쌓이면_건수가_나온다() throws Exception {
        jdbc.update("UPDATE line_status SET status = 'STOPPED', reason = '부품 부족: P-MTR' WHERE id = 1");
        jdbc.update("""
                INSERT INTO interface_outbox (event_type, aggregate_id, idempotency_key, payload, status, retry_count,
                                              next_retry_at, created_at)
                VALUES ('GOODS_RECEIPT', 1, 'T-1', '{}', 'PENDING', 0, '2099-01-01', NOW()),
                       ('GOODS_RECEIPT', 2, 'T-2', '{}', 'RETRY', 1, '2099-01-01', NOW()),
                       ('GOODS_RECEIPT', 3, 'T-3', '{}', 'FAILED', 5, '2099-01-01', NOW()),
                       ('GOODS_RECEIPT', 4, 'T-4', '{}', 'SENT', 0, '2099-01-01', NOW())
                """);
        try {
            String scraped = scrape();

            assertThat(value(scraped, "partflow_line_stopped")).isEqualTo(1);
            assertThat(value(scraped, "partflow_outbox_pending")).isEqualTo(2);
            assertThat(value(scraped, "partflow_outbox_failed")).isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM interface_outbox WHERE idempotency_key LIKE 'T-%'");
            jdbc.update("UPDATE line_status SET status = 'RUNNING', reason = NULL WHERE id = 1");
        }
    }

    @Test
    void MRP를_돌리면_실행_시간이_기록된다() throws Exception {
        long before = registry.timer("partflow.mrp.duration").count();

        mvc.perform(post("/api/mrp/runs")).andExpect(status().isCreated());

        assertThat(registry.timer("partflow.mrp.duration").count()).isEqualTo(before + 1);
        assertThat(value(scrape(), "partflow_mrp_duration_seconds_count")).isEqualTo(before + 1);
    }

    @Test
    void 요청마다_traceId를_만들어_응답_헤더로_돌려주고_받은_값이_있으면_그대로_쓴다() throws Exception {
        String made = mvc.perform(get("/api/line-status")).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("X-Trace-Id");
        assertThat(made).matches("[0-9a-f]{16}");

        mvc.perform(get("/api/line-status").header("X-Trace-Id", "sim-step-0042"))
                .andExpect(header().string("X-Trace-Id", "sim-step-0042"));
        // 로그에 그대로 들어가는 값이라, 줄바꿈 같은 것이 섞이면 버리고 새로 만든다
        String replaced = mvc.perform(get("/api/line-status").header("X-Trace-Id", "a b\tc"))
                .andReturn().getResponse().getHeader("X-Trace-Id");
        assertThat(replaced).matches("[0-9a-f]{16}");
    }
}
