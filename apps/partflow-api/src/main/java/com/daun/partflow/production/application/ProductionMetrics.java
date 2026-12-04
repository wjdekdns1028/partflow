package com.daun.partflow.production.application;

import com.daun.partflow.production.domain.ProductionEvents.CarProduced;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 생산 지표(요구사항 8.3). partflow_vehicles_produced_total은 생산 트랜잭션이 커밋된 뒤에만 오른다
 * (롤백된 생산은 세지 않는다). partflow_line_stopped는 라인이 멈춰 있으면 1, 아니면 0이다.
 */
@Component
public class ProductionMetrics {

    private final Counter produced;

    public ProductionMetrics(MeterRegistry registry, LineService lineService) {
        this.produced = Counter.builder("partflow.vehicles.produced").description("생산한 차 대수")
                .register(registry);
        Gauge.builder("partflow.line.stopped", () -> "STOPPED".equals(lineService.current().status()) ? 1 : 0)
                .description("라인 정지 여부(0/1)").register(registry);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(CarProduced event) {
        produced.increment();
    }
}
