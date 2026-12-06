package com.daun.partflow.production.application;

import com.daun.partflow.bom.domain.BomCycleChecker;
import com.daun.partflow.bom.infra.BomMapper;
import com.daun.partflow.bom.infra.ExplodeRow;
import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.common.sequence.NumberSequence;
import com.daun.partflow.inventory.application.InventoryService;
import com.daun.partflow.inventory.application.InventoryService.StockOut;
import com.daun.partflow.inventory.domain.Inventory;
import com.daun.partflow.master.domain.Spec;
import com.daun.partflow.master.infra.SpecRepository;
import com.daun.partflow.production.api.VehicleResponse;
import com.daun.partflow.production.api.VehicleResponse.UsedLot;
import com.daun.partflow.production.domain.ProductionEvents.CarProduced;
import com.daun.partflow.production.domain.ProductionEvents.Missing;
import com.daun.partflow.production.domain.ProductionPlan;
import com.daun.partflow.production.domain.Vehicle;
import com.daun.partflow.production.infra.ProductionMapper;
import com.daun.partflow.production.infra.ProductionMapper.ConsumptionRow;
import com.daun.partflow.production.infra.ProductionPlanRepository;
import com.daun.partflow.production.infra.VehicleRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 차 한 대 생산(FR-PRD-01~04). 성공하면 아래가 한 트랜잭션으로 반영된다:
 * vehicle, LOT별 lot_consumption, LOT 잔량 차감, 재고 차감, inventory_tx(ISSUE), 계획 진척, 라인 재개.
 *
 * <p>잠금 순서는 항상 inventory(item_id 오름차순) → production_plan → lot이다. 동시에 들어온 생산은
 * 재고 행에서 줄을 서므로 같은 부품을 두 번 쓰거나 계획 수량을 넘겨 만들지 않는다.
 */
@Service
public class ProductionService {

    /** 사양 하나로 차 1대를 만들 때 필요한 BUY 품목과 수량. */
    private record Requirement(Spec spec, Map<Long, Integer> qtyByItem, Map<Long, String> codeByItem) {
    }

    private final ProductionPlanRepository planRepository;
    private final SpecRepository specRepository;
    private final VehicleRepository vehicleRepository;
    private final ProductionMapper productionMapper;
    private final BomMapper bomMapper;
    private final InventoryService inventoryService;
    private final LineService lineService;
    private final NumberSequence numberSequence;
    private final BusinessClock businessClock;
    private final ApplicationEventPublisher events;

    public ProductionService(ProductionPlanRepository planRepository, SpecRepository specRepository,
            VehicleRepository vehicleRepository, ProductionMapper productionMapper,
            BomMapper bomMapper, InventoryService inventoryService, LineService lineService,
            NumberSequence numberSequence, BusinessClock businessClock, ApplicationEventPublisher events) {
        this.planRepository = planRepository;
        this.specRepository = specRepository;
        this.vehicleRepository = vehicleRepository;
        this.productionMapper = productionMapper;
        this.bomMapper = bomMapper;
        this.inventoryService = inventoryService;
        this.lineService = lineService;
        this.numberSequence = numberSequence;
        this.businessClock = businessClock;
        this.events = events;
    }

    /**
     * @param specCode 있으면 그 사양의 가장 이른 열린 계획만 후보. 없으면 열린 계획 전체를 납기 순으로 훑어
     *                 만들 수 있는 첫 계획으로 생산한다.
     */
    @Transactional
    public VehicleResponse produce(String specCode) {
        boolean specGiven = specCode != null && !specCode.isBlank();
        Long specFilter = specGiven
                ? specRepository.findBySpecCode(specCode).map(Spec::getId)
                        .orElseThrow(() -> BusinessException.notFound("사양", specCode))
                : null;
        LocalDateTime now = businessClock.now();

        // 1) 후보 사양. 계획 엔티티는 아직 올리지 않는다(아래 4번의 잠금 조회가 최신 값을 읽어야 한다).
        List<Long> specIds = planRepository.findOpenSpecIds().stream()
                .filter(id -> specFilter == null || specFilter.equals(id)).toList();
        if (specIds.isEmpty()) {
            throw new BusinessException(ErrorCode.NO_OPEN_PLAN);
        }

        // 2) 사양별 차 1대분 필요 수량(정전개의 BUY 품목, 기준일은 업무 시각의 오늘)
        Map<Long, Requirement> requirementBySpec = new HashMap<>();
        for (Long specId : specIds) {
            requirementBySpec.put(specId, requirementOf(specId, now));
        }

        // 3) 재고 행 잠금: 후보 사양들에 필요한 모든 BUY 품목을 item_id 오름차순으로
        List<Long> itemIds = requirementBySpec.values().stream()
                .flatMap(r -> r.qtyByItem().keySet().stream()).distinct().toList();
        Map<Long, Inventory> inventoryByItem = inventoryService.lockAll(itemIds).stream()
                .collect(Collectors.toMap(Inventory::getItemId, Function.identity()));

        // 4) 열린 계획을 납기 순으로 잠그며 다시 읽는다. 재고 잠금을 기다리는 사이 다른 요청이
        //    계획을 채웠을 수 있으므로 여기서 읽은 값이 기준이다.
        List<ProductionPlan> plans = planRepository.findOpenForUpdate().stream()
                .filter(plan -> requirementBySpec.containsKey(plan.getSpecId())).toList();
        if (specGiven && !plans.isEmpty()) {
            plans = plans.subList(0, 1);   // 그 사양의 가장 이른 계획 하나만 후보
        }
        if (plans.isEmpty()) {
            throw new BusinessException(ErrorCode.NO_OPEN_PLAN);
        }

        // 5) 만들 수 있는 첫 계획. 하나도 없으면 가장 이른 계획 기준으로 부족한 부품을 알려준다.
        ProductionPlan plan = plans.stream()
                .filter(candidate -> missingFor(requirementBySpec.get(candidate.getSpecId()), inventoryByItem).isEmpty())
                .findFirst().orElse(null);
        if (plan == null) {
            List<Missing> missing = missingFor(requirementBySpec.get(plans.get(0).getSpecId()), inventoryByItem);
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK, ErrorCode.INSUFFICIENT_STOCK.defaultMessage(),
                    Map.of("missing", missing));
        }
        Requirement requirement = requirementBySpec.get(plan.getSpecId());
        Spec spec = requirement.spec();

        // 6) 차량 기록. VIN 순번은 사양 구분 없이 하나로 이어진다.
        int seq = numberSequence.nextValue("VIN");
        String vin = Vehicle.vinOf(spec.getSpecCode(), seq);
        Vehicle vehicle = vehicleRepository.save(Vehicle.produced(vin, seq, spec.getId(), plan.getId(), now));

        // 7) 품목마다(item_id 오름차순) LOT을 선입선출로 차감하고, LOT별로 lot_consumption을 남긴다.
        //    재고 잠금을 쥔 구간이라 LOT 조회와 기록을 품목 묶음으로 한 번씩만 보낸다(요구사항 8.2).
        Map<Inventory, Integer> needs = new HashMap<>();
        requirement.qtyByItem().forEach((itemId, qty) -> needs.put(inventoryByItem.get(itemId), qty));
        List<UsedLot> usedLots = new ArrayList<>();
        List<ConsumptionRow> consumptions = new ArrayList<>();
        inventoryService.issueAll(needs, vehicle.getId(), now).forEach((itemId, outs) -> {
            for (StockOut out : outs) {
                consumptions.add(new ConsumptionRow(out.lotId(), itemId, out.qty()));
                usedLots.add(new UsedLot(requirement.codeByItem().get(itemId), out.lotNo(), out.qty()));
            }
        });
        if (!consumptions.isEmpty()) {
            productionMapper.insertConsumptions(vehicle.getId(), consumptions);
        }
        usedLots.sort(Comparator.comparing(UsedLot::itemCode));   // 안정 정렬: 같은 품목 안에서는 선입선출 순서 유지

        // 8) 계획 진척, 라인 재개(정지 상태였을 때만), 이벤트
        plan.produceOne();
        lineService.resumeIfStopped(now);
        events.publishEvent(new CarProduced(vehicle.getId(), vin, seq, spec.getSpecCode(), plan.getPlanNo(), now, false));
        return new VehicleResponse(vin, spec.getSpecCode(), plan.getPlanNo(), now, usedLots);
    }

    private Requirement requirementOf(Long specId, LocalDateTime now) {
        Spec spec = specRepository.findById(specId).orElseThrow();
        Map<Long, Integer> qtyByItem = new HashMap<>();
        Map<Long, String> codeByItem = new HashMap<>();
        for (ExplodeRow row : bomMapper.explode(spec.getFgItemId(), specId, now.toLocalDate(),
                BomCycleChecker.MAX_DEPTH)) {
            if ("BUY".equals(row.getProcurementType())) {
                // 같은 품목이 BOM의 여러 경로에 나오면(볼트) 합친다.
                qtyByItem.merge(row.getItemId(), Math.toIntExact(row.getTotalQty()), Integer::sum);
                codeByItem.put(row.getItemId(), row.getItemCode());
            }
        }
        return new Requirement(spec, qtyByItem, codeByItem);
    }

    private List<Missing> missingFor(Requirement requirement, Map<Long, Inventory> inventoryByItem) {
        List<Missing> missing = new ArrayList<>();
        requirement.qtyByItem().forEach((itemId, required) -> {
            int available = inventoryByItem.get(itemId).getOnHandQty();
            if (available < required) {
                missing.add(new Missing(requirement.codeByItem().get(itemId), required, available));
            }
        });
        missing.sort(Comparator.comparing(Missing::itemCode));
        return missing;
    }
}
