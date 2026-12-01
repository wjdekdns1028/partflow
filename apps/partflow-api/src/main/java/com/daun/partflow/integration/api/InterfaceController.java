package com.daun.partflow.integration.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.integration.application.OutboxQueryService;
import com.daun.partflow.integration.domain.OutboxStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 본사 ERP 연계 현황과 수동 재처리(FR-ERP-05). */
@RestController
@RequestMapping("/api/interfaces")
public class InterfaceController {

    private final OutboxQueryService outboxQueryService;

    public InterfaceController(OutboxQueryService outboxQueryService) {
        this.outboxQueryService = outboxQueryService;
    }

    @GetMapping("/outbox")
    public PageResponse<OutboxResponse> outbox(@RequestParam(required = false) OutboxStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return outboxQueryService.list(status, page, size);
    }

    /** FAILED가 된 전표를 다시 보내게 한다. */
    @PostMapping("/outbox/{id}/retry")
    public OutboxResponse retry(@PathVariable Long id) {
        return outboxQueryService.retry(id);
    }

    @GetMapping("/summary")
    public OutboxSummaryResponse summary() {
        return outboxQueryService.summary();
    }
}
