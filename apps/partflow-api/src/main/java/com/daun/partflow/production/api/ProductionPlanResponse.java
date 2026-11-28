package com.daun.partflow.production.api;

import com.daun.partflow.production.domain.PlanStatus;
import com.daun.partflow.production.domain.ProductionPlan;
import java.time.LocalDateTime;

public record ProductionPlanResponse(String planNo, String specCode, int qty, int producedQty, LocalDateTime dueAt,
        PlanStatus status) {

    public static ProductionPlanResponse of(ProductionPlan plan, String specCode) {
        return new ProductionPlanResponse(plan.getPlanNo(), specCode, plan.getQty(), plan.getProducedQty(),
                plan.getDueAt(), plan.getStatus());
    }
}
