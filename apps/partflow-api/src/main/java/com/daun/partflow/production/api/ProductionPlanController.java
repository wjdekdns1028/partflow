package com.daun.partflow.production.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.production.application.ProductionPlanService;
import com.daun.partflow.production.domain.PlanStatus;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/production-plans")
public class ProductionPlanController {

    private final ProductionPlanService planService;

    public ProductionPlanController(ProductionPlanService planService) {
        this.planService = planService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductionPlanResponse create(@Valid @RequestBody ProductionPlanRequest request) {
        return planService.create(request);
    }

    @GetMapping
    public PageResponse<ProductionPlanResponse> list(@RequestParam(required = false) PlanStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return planService.list(status, page, size);
    }
}
