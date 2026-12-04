package com.daun.partflow.inventory.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.inventory.application.InventoryQueryService;
import com.daun.partflow.inventory.domain.LotStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 재고는 조회만 된다. 재고를 직접 수정하는 API는 만들지 않는다(요구사항 3.2). */
@RestController
public class InventoryController {

    private final InventoryQueryService queryService;

    public InventoryController(InventoryQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/api/inventory")
    public PageResponse<InventoryResponse> inventory(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queryService.inventory(page, size);
    }

    /** 기간 사용량(FR-KPI-01). BASELINE 모드의 시뮬레이터가 지난주 사용량을 볼 때 쓴다. */
    @GetMapping("/api/inventory/usage")
    public List<UsageResponse> usage(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return queryService.usage(from, to);
    }

    @GetMapping("/api/lots")
    public PageResponse<LotResponse> lots(@RequestParam(required = false) String itemCode,
            @RequestParam(required = false) LotStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queryService.lots(itemCode, status, page, size);
    }
}
