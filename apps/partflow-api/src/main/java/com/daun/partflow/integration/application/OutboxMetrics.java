package com.daun.partflow.integration.application;

import com.daun.partflow.integration.domain.OutboxStatus;
import com.daun.partflow.integration.infra.OutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Outbox 지표(요구사항 8.3). 값은 Prometheus가 긁을 때마다 DB에서 센다.
 * partflow_outbox_pending: 아직 ERP에 가지 못한 전표(PENDING, RETRY, SENDING), partflow_outbox_failed: 포기한 전표.
 */
@Component
public class OutboxMetrics implements MeterBinder {

    private static final List<OutboxStatus> WAITING =
            List.of(OutboxStatus.PENDING, OutboxStatus.RETRY, OutboxStatus.SENDING);

    private final OutboxRepository outboxRepository;

    public OutboxMetrics(OutboxRepository outboxRepository) {
        this.outboxRepository = outboxRepository;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("partflow.outbox.pending", () -> outboxRepository.countByStatusIn(WAITING))
                .description("ERP로 보내기를 기다리는 전표 수").register(registry);
        Gauge.builder("partflow.outbox.failed", () -> outboxRepository.countByStatusIn(List.of(OutboxStatus.FAILED)))
                .description("자동 재시도를 포기한 전표 수").register(registry);
    }
}
