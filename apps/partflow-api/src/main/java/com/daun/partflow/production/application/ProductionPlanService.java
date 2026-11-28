package com.daun.partflow.production.application;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.sequence.NumberSequence;
import com.daun.partflow.master.domain.Spec;
import com.daun.partflow.master.infra.SpecRepository;
import com.daun.partflow.production.api.ProductionPlanRequest;
import com.daun.partflow.production.api.ProductionPlanResponse;
import com.daun.partflow.production.domain.PlanStatus;
import com.daun.partflow.production.domain.ProductionPlan;
import com.daun.partflow.production.infra.ProductionPlanRepository;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 생산계획 등록·조회. 딜러(시뮬레이터)가 주문을 계획으로 등록한다(FR-SIM-10). */
@Service
@Transactional(readOnly = true)
public class ProductionPlanService {

    private final ProductionPlanRepository planRepository;
    private final SpecRepository specRepository;
    private final NumberSequence numberSequence;
    private final BusinessClock businessClock;

    public ProductionPlanService(ProductionPlanRepository planRepository, SpecRepository specRepository,
            NumberSequence numberSequence, BusinessClock businessClock) {
        this.planRepository = planRepository;
        this.specRepository = specRepository;
        this.numberSequence = numberSequence;
        this.businessClock = businessClock;
    }

    @Transactional
    public ProductionPlanResponse create(ProductionPlanRequest request) {
        Spec spec = specRepository.findBySpecCode(request.specCode())
                .orElseThrow(() -> BusinessException.notFound("사양", request.specCode()));
        String planNo = numberSequence.next("PP", businessClock.today(), 3);
        ProductionPlan plan = planRepository.save(
                ProductionPlan.create(planNo, spec.getId(), request.qty(), request.dueAt()));
        return ProductionPlanResponse.of(plan, spec.getSpecCode());
    }

    public PageResponse<ProductionPlanResponse> list(PlanStatus status, int page, int size) {
        Pageable pageable = PageResponse.pageable(page, size, Sort.by("dueAt", "id"));
        Page<ProductionPlan> plans = status == null
                ? planRepository.findAll(pageable)
                : planRepository.findByStatus(status, pageable);
        Map<Long, String> specCodes = specRepository.findAll().stream()
                .collect(Collectors.toMap(Spec::getId, Spec::getSpecCode));
        return PageResponse.of(plans, plan -> ProductionPlanResponse.of(plan, specCodes.get(plan.getSpecId())));
    }
}
