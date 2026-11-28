package com.daun.partflow.master.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.master.application.MasterQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MasterQueryController {

    private final MasterQueryService masterQueryService;

    public MasterQueryController(MasterQueryService masterQueryService) {
        this.masterQueryService = masterQueryService;
    }

    @GetMapping("/api/suppliers")
    public PageResponse<SupplierResponse> suppliers(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return masterQueryService.suppliers(page, size);
    }

    @GetMapping("/api/specs")
    public PageResponse<SpecResponse> specs(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return masterQueryService.specs(page, size);
    }
}
