package com.daun.partflow.quality.application;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.production.domain.Vehicle;
import com.daun.partflow.production.infra.VehicleRepository;
import com.daun.partflow.quality.api.ServiceClaimRequest;
import com.daun.partflow.quality.api.ServiceClaimResponse;
import com.daun.partflow.quality.api.SuspectResponse;
import com.daun.partflow.quality.domain.QualityEvents.Suspect;
import com.daun.partflow.quality.domain.ServiceClaim;
import com.daun.partflow.quality.infra.ClaimMapper;
import com.daun.partflow.quality.infra.ClaimMapper.UsedLot;
import com.daun.partflow.quality.infra.QualityIssueRepository;
import com.daun.partflow.quality.infra.ServiceClaimRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 정비 클레임(FR-QA-02)과 의심 LOT 조회(FR-QA-04).
 * 같은 LOT의 클레임이 최근 168시간(가상) 안에 3건 이상이면 의심 이벤트를 낸다.
 * 불량 등록은 자동으로 하지 않는다(담당자가 판단한다).
 */
@Service
public class ServiceClaimService {

    public static final int SUSPECT_WINDOW_HOURS = 168;
    public static final int SUSPECT_MIN_CLAIMS = 3;

    private final ServiceClaimRepository claimRepository;
    private final ClaimMapper claimMapper;
    private final VehicleRepository vehicleRepository;
    private final ItemRepository itemRepository;
    private final QualityIssueRepository issueRepository;
    private final BusinessClock businessClock;
    private final ApplicationEventPublisher events;

    public ServiceClaimService(ServiceClaimRepository claimRepository, ClaimMapper claimMapper,
            VehicleRepository vehicleRepository, ItemRepository itemRepository,
            QualityIssueRepository issueRepository, BusinessClock businessClock,
            ApplicationEventPublisher events) {
        this.claimRepository = claimRepository;
        this.claimMapper = claimMapper;
        this.vehicleRepository = vehicleRepository;
        this.itemRepository = itemRepository;
        this.issueRepository = issueRepository;
        this.businessClock = businessClock;
        this.events = events;
    }

    @Transactional
    public ServiceClaimResponse register(ServiceClaimRequest request) {
        Vehicle vehicle = vehicleRepository.findByVin(request.vin())
                .orElseThrow(() -> BusinessException.notFound("차량", request.vin()));
        Item item = itemRepository.findByItemCode(request.itemCode())
                .orElseThrow(() -> BusinessException.notFound("품목", request.itemCode()));
        UsedLot lot = chooseLot(claimMapper.findUsedLots(vehicle.getId(), item.getId()), request.lotNo());

        LocalDateTime now = businessClock.now();
        ServiceClaim claim = claimRepository.saveAndFlush(ServiceClaim.of(vehicle.getId(), item.getId(),
                lot == null ? null : lot.lotId(), request.symptom(), now));

        long recentCount = 0;
        boolean suspect = false;
        if (lot != null) {
            recentCount = claimMapper.countClaimsSince(lot.lotId(), now.minusHours(SUSPECT_WINDOW_HOURS));
            // 이미 품질 이슈 이력이 있는 LOT은 담당자가 알고 있으므로 다시 알리지 않는다(의심 LOT 조회와 같은 기준).
            suspect = recentCount >= SUSPECT_MIN_CLAIMS && !issueRepository.existsByLotId(lot.lotId());
            if (suspect) {
                events.publishEvent(new Suspect(lot.lotNo(), lot.supplierCode(), recentCount));
            }
        }
        return new ServiceClaimResponse(claim.getId(), vehicle.getVin(), item.getItemCode(),
                lot == null ? null : lot.lotNo(), request.symptom(), now, recentCount, suspect);
    }

    /**
     * 클레임에 기록할 LOT.
     * <ul>
     *   <li>lotNo가 있으면 그 차에 투입된 LOT인지 검증하고 쓴다(아니면 400).</li>
     *   <li>없으면 투입 수량이 가장 많은 LOT, 같으면 먼저 입고된 LOT(목록의 첫 행).</li>
     *   <li>그 차에 그 품목이 투입되지 않았으면 LOT 없이 저장한다(null).</li>
     * </ul>
     */
    private UsedLot chooseLot(List<UsedLot> usedLots, String requestedLotNo) {
        if (requestedLotNo != null && !requestedLotNo.isBlank()) {
            return usedLots.stream().filter(lot -> lot.lotNo().equals(requestedLotNo)).findFirst()
                    .orElseThrow(() -> BusinessException.invalidField("lotNo",
                            "이 차의 이 품목에 투입된 LOT이 아닙니다: " + requestedLotNo));
        }
        return usedLots.isEmpty() ? null : usedLots.get(0);
    }

    @Transactional(readOnly = true)
    public List<SuspectResponse> suspects() {
        LocalDateTime since = businessClock.now().minusHours(SUSPECT_WINDOW_HOURS);
        return claimMapper.findSuspects(since, SUSPECT_MIN_CLAIMS).stream().map(SuspectResponse::of).toList();
    }
}
