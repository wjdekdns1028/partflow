package com.daun.partflow.production.infra;

import com.daun.partflow.production.domain.PlanStatus;
import com.daun.partflow.production.domain.ProductionPlan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductionPlanRepository extends JpaRepository<ProductionPlan, Long> {

    Page<ProductionPlan> findByStatus(PlanStatus status, Pageable pageable);
}
