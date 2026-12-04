package com.daun.partflow.world.application;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.daun.partflow.bom.domain.BomCycleChecker;
import com.daun.partflow.bom.infra.BomMapper;
import com.daun.partflow.bom.infra.ExplodeRow;
import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.master.domain.Spec;
import com.daun.partflow.master.domain.Supplier;
import com.daun.partflow.master.infra.SpecRepository;
import com.daun.partflow.master.infra.SupplierRepository;
import com.daun.partflow.production.infra.LineStatusRepository;
import com.daun.partflow.quality.application.ServiceClaimService;
import com.daun.partflow.production.infra.LineStatusRepository.LineState;
import com.daun.partflow.world.api.FactoryResponse;
import com.daun.partflow.world.api.SnapshotResponse;
import com.daun.partflow.world.api.SupplierPanelResponse;
import com.daun.partflow.world.infra.WorldMapper;
import com.daun.partflow.world.infra.WorldMapper.ClockRow;
import com.daun.partflow.world.infra.WorldMapper.DeliveryStat;

/**
 * 3D 월드용 조회. 계산은 여기서 하고 3D는 받은 값을 그대로 보여준다.
 * 조회마다 읽기 전용 트랜잭션 하나로 묶어, 여러 쿼리가 같은 시점의 데이터를 보게 한다.
 */
@Service
@Transactional(readOnly = true)
public class WorldQueryService {

    static final int RECENT_VEHICLES = 21;
    static final int RECENT_LOTS = 4;
    static final int RECENT_NOTICES = 5;

    private final WorldMapper worldMapper;
    private final BomMapper bomMapper;
    private final SpecRepository specRepository;
    private final SupplierRepository supplierRepository;
    private final LineStatusRepository lineStatusRepository;
    private final BusinessClock businessClock;
    private final ServiceClaimService serviceClaimService;
    private final KpiBoard kpiBoard;

    public WorldQueryService(WorldMapper worldMapper, BomMapper bomMapper, SpecRepository specRepository,
            SupplierRepository supplierRepository, LineStatusRepository lineStatusRepository,
            BusinessClock businessClock, ServiceClaimService serviceClaimService, KpiBoard kpiBoard) {
        this.kpiBoard = kpiBoard;
        this.serviceClaimService = serviceClaimService;
        this.worldMapper = worldMapper;
        this.bomMapper = bomMapper;
        this.specRepository = specRepository;
        this.supplierRepository = supplierRepository;
        this.lineStatusRepository = lineStatusRepository;
        this.businessClock = businessClock;
    }

    public SnapshotResponse snapshot() {
        ClockRow clock = worldMapper.findClock();
        LineState line = lineStatusRepository.current();
        return new SnapshotResponse(clock.simTime(), clock.speed(),
                new SnapshotResponse.Line(line.status(), line.reason()),
                worldMapper.countVehicles(),
                worldMapper.findSuppliers(),
                worldMapper.findInTransit(),
                worldMapper.findRecentVehicles(RECENT_VEHICLES),
                worldMapper.findOpenIssues(),
                // 의심 LOT 조회(GET /api/quality/suspects)와 같은 로직을 쓴다. 기준이 둘로 갈리지 않게.
                serviceClaimService.suspects().stream()
                        .map(s -> new SnapshotResponse.Suspect(s.lotNo(), s.supplierCode(), s.claimCount()))
                        .toList(),
                kpiBoard.last());
    }

    public FactoryResponse factory() {
        LineState line = lineStatusRepository.current();
        Map<Long, Integer> maxPerVehicle = maxPerVehicleByItem(businessClock.today());
        List<FactoryResponse.Item> items = worldMapper.findStock().stream()
                .map(stock -> {
                    Integer perVehicle = maxPerVehicle.get(stock.itemId());
                    Integer covered = perVehicle == null ? null : stock.onHandQty() / perVehicle;
                    return new FactoryResponse.Item(stock.itemCode(), stock.name(), stock.onHandQty(), covered);
                }).toList();
        return new FactoryResponse(new FactoryResponse.Line(line.status(), line.reason(), line.changedAt()),
                items, worldMapper.findOpenOrders());
    }

    public SupplierPanelResponse supplier(String code) {
        Supplier supplier = supplierRepository.findBySupplierCode(code)
                .orElseThrow(() -> BusinessException.notFound("협력사", code));
        DeliveryStat stat = worldMapper.findDeliveryStat(supplier.getId());
        return new SupplierPanelResponse(supplier.getSupplierCode(), supplier.getName(), supplier.getStatus().name(),
                stat.deliveryCount(), stat.lateCount(),
                worldMapper.findRecentLots(supplier.getId(), RECENT_LOTS),
                worldMapper.findRecentNotices(supplier.getId(), RECENT_NOTICES));
    }

    /**
     * 품목별로, 그 품목을 쓰는 사양 중 차 1대에 가장 많이 드는 수량.
     * 대당 소요량은 생산(FR-PRD-02)과 같은 방식으로 구한다: 사양의 BOM을 오늘 날짜로 전개해 구매품만 합친다.
     */
    private Map<Long, Integer> maxPerVehicleByItem(LocalDate date) {
        Map<Long, Integer> max = new HashMap<>();
        for (Spec spec : specRepository.findAll()) {
            Map<Long, Integer> perVehicle = new HashMap<>();
            for (ExplodeRow row : bomMapper.explode(spec.getFgItemId(), spec.getId(), date,
                    BomCycleChecker.MAX_DEPTH)) {
                if ("BUY".equals(row.getProcurementType())) {
                    perVehicle.merge(row.getItemId(), Math.toIntExact(row.getTotalQty()), Integer::sum);
                }
            }
            perVehicle.forEach((itemId, qty) -> max.merge(itemId, qty, Math::max));
        }
        return max;
    }
}
