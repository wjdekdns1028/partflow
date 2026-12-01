package com.daun.partflow.integration.application;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.integration.api.OutboxResponse;
import com.daun.partflow.integration.api.OutboxSummaryResponse;
import com.daun.partflow.integration.api.OutboxSummaryResponse.TypeStatus;
import com.daun.partflow.integration.domain.InterfaceOutbox;
import com.daun.partflow.integration.domain.OutboxStatus;
import com.daun.partflow.integration.infra.OutboxRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 연계 현황 조회와 수동 재처리(FR-ERP-05). */
@Service
public class OutboxQueryService {

    private final OutboxRepository outboxRepository;
    private final Clock systemClock;

    public OutboxQueryService(OutboxRepository outboxRepository, Clock systemClock) {
        this.outboxRepository = outboxRepository;
        this.systemClock = systemClock;
    }

    @Transactional(readOnly = true)
    public PageResponse<OutboxResponse> list(OutboxStatus status, int page, int size) {
        Pageable pageable = PageResponse.pageable(page, size, Sort.by(Sort.Direction.DESC, "id"));
        Page<InterfaceOutbox> rows = status == null
                ? outboxRepository.findAll(pageable)
                : outboxRepository.findByStatus(status, pageable);
        return PageResponse.of(rows, OutboxResponse::of);
    }

    /**
     * 수동 재처리: FAILED → RETRY, retry_count를 0으로 되돌리고 바로 보낼 수 있게 한다.
     * 실제 전송은 다음 Relay 실행이 한다. FAILED가 아니면 409 INVALID_STATE.
     */
    @Transactional
    public OutboxResponse retry(Long id) {
        InterfaceOutbox outbox = outboxRepository.findByIdForUpdate(id)
                .orElseThrow(() -> BusinessException.notFound("Outbox", String.valueOf(id)));
        outbox.retryManually(LocalDateTime.now(systemClock));
        return OutboxResponse.of(outbox);
    }

    @Transactional(readOnly = true)
    public OutboxSummaryResponse summary() {
        List<TypeStatus> byType = outboxRepository.countByTypeAndStatus().stream()
                .map(row -> new TypeStatus(row.getEventType().name(), row.getStatus().name(), row.getCount()))
                .sorted(Comparator.comparing(TypeStatus::eventType).thenComparing(TypeStatus::status))
                .toList();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (OutboxStatus status : OutboxStatus.values()) {
            byStatus.put(status.name(), 0L);   // 건수가 0인 상태도 보여 준다
        }
        long total = 0;
        for (TypeStatus row : byType) {
            byStatus.merge(row.status(), row.count(), Long::sum);
            total += row.count();
        }
        return new OutboxSummaryResponse(total, byStatus, byType);
    }
}
