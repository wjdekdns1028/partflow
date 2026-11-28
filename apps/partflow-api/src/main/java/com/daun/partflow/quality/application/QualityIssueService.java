package com.daun.partflow.quality.application;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.common.sequence.NumberSequence;
import com.daun.partflow.inventory.application.InventoryService;
import com.daun.partflow.inventory.domain.Inventory;
import com.daun.partflow.inventory.infra.LotRepository;
import com.daun.partflow.inventory.infra.LotRepository.LotRef;
import com.daun.partflow.quality.api.QualityIssueRequest;
import com.daun.partflow.quality.api.QualityIssueResponse;
import com.daun.partflow.quality.api.RecallResponse;
import com.daun.partflow.quality.domain.Disposition;
import com.daun.partflow.quality.domain.IssueStatus;
import com.daun.partflow.quality.domain.QualityEvents.IssueClosed;
import com.daun.partflow.quality.domain.QualityEvents.IssueOpened;
import com.daun.partflow.quality.domain.QualityIssue;
import com.daun.partflow.quality.infra.QualityIssueRepository;
import com.daun.partflow.quality.infra.QualityIssueRepository.IssueRef;
import com.daun.partflow.quality.infra.QualityMapper;
import com.daun.partflow.quality.infra.QualityMapper.IssueRow;
import com.daun.partflow.trace.infra.TraceMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 불량 등록(FR-QA-01), 종료(FR-QA-03), 리콜 목록(FR-TRC-03).
 *
 * <p>재고를 바꾸므로 잠금 순서는 inventory → lot이다(요구사항 3.2). 같은 LOT에 대한 요청이 동시에 와도
 * 재고 행에서 줄을 선다.
 */
@Service
public class QualityIssueService {

    /** 응답과 이벤트에 담는 영향 차량 VIN의 최대 개수. */
    public static final int MAX_AFFECTED_VINS = 200;

    private final QualityIssueRepository issueRepository;
    private final QualityMapper qualityMapper;
    private final TraceMapper traceMapper;
    private final LotRepository lotRepository;
    private final InventoryService inventoryService;
    private final NumberSequence numberSequence;
    private final BusinessClock businessClock;
    private final ApplicationEventPublisher events;

    public QualityIssueService(QualityIssueRepository issueRepository, QualityMapper qualityMapper,
            TraceMapper traceMapper, LotRepository lotRepository, InventoryService inventoryService,
            NumberSequence numberSequence, BusinessClock businessClock, ApplicationEventPublisher events) {
        this.issueRepository = issueRepository;
        this.qualityMapper = qualityMapper;
        this.traceMapper = traceMapper;
        this.lotRepository = lotRepository;
        this.inventoryService = inventoryService;
        this.numberSequence = numberSequence;
        this.businessClock = businessClock;
        this.events = events;
    }

    /**
     * 불량 등록: AVAILABLE LOT이면 격리하고 남은 수량을 재고에서 뺀다.
     * DEPLETED LOT에도 등록할 수 있고, 이때는 재고와 LOT 상태를 그대로 둔다.
     */
    @Transactional
    public QualityIssueResponse register(QualityIssueRequest request) {
        LotRef lot = lotRepository.findRefByLotNo(request.lotNo())
                .orElseThrow(() -> BusinessException.notFound("LOT", request.lotNo()));
        Inventory inventory = inventoryService.lock(lot.getItemId());
        if (!issueRepository.findOpenByLotIdForUpdate(lot.getLotId()).isEmpty()) {
            throw new BusinessException(ErrorCode.ISSUE_ALREADY_OPEN, ErrorCode.ISSUE_ALREADY_OPEN.defaultMessage(),
                    Map.of("lotNo", request.lotNo()));
        }

        LocalDateTime now = businessClock.now();
        String issueNo = numberSequence.next("QI", now.toLocalDate(), 3);
        QualityIssue issue = issueRepository.saveAndFlush(
                QualityIssue.open(issueNo, lot.getLotId(), request.source(), request.description(), now));
        inventoryService.quarantine(inventory, lot.getLotId(), issue.getId(), now);
        issueRepository.flush();

        List<String> vins = traceMapper.findVinsByLot(lot.getLotId(), MAX_AFFECTED_VINS);
        IssueRow row = qualityMapper.findIssue(issueNo);
        events.publishEvent(new IssueOpened(issueNo, row.lotNo(), row.supplierCode(), row.source(),
                row.affectedCount(), vins));
        return QualityIssueResponse.of(row, vins);
    }

    /**
     * 이슈 종료. 폐기·복원은 격리 중인 LOT에만 적용한다. DEPLETED LOT에 걸린 이슈는 이슈만 닫는다.
     * <ul>
     *   <li>SCRAP: LOT 잔량 0, DEPLETED. 재고는 격리 때 이미 뺐으므로 바뀌지 않는다.</li>
     *   <li>RELEASE: LOT을 AVAILABLE로 되돌리고 재고를 복원한다(ADJUST).</li>
     * </ul>
     */
    @Transactional
    public QualityIssueResponse close(String issueNo, Disposition disposition) {
        IssueRef ref = issueRepository.findRefByIssueNo(issueNo)
                .orElseThrow(() -> BusinessException.notFound("품질 이슈", issueNo));
        LotRef lot = lotRepository.findRefById(ref.getLotId()).orElseThrow();
        Inventory inventory = inventoryService.lock(lot.getItemId());
        QualityIssue issue = issueRepository.findByIdForUpdate(ref.getIssueId()).orElseThrow();

        LocalDateTime now = businessClock.now();
        issue.close(disposition, now);   // 이미 닫혀 있으면 409
        if (disposition == Disposition.SCRAP) {
            inventoryService.scrap(lot.getLotId());
        } else {
            inventoryService.release(inventory, lot.getLotId(), issue.getId(), now);
        }
        issueRepository.flush();

        List<String> vins = traceMapper.findVinsByLot(lot.getLotId(), MAX_AFFECTED_VINS);
        IssueRow row = qualityMapper.findIssue(issueNo);
        events.publishEvent(new IssueClosed(issueNo, row.lotNo(), disposition.name(), vins));
        return QualityIssueResponse.of(row, vins);
    }

    @Transactional(readOnly = true)
    public PageResponse<QualityIssueResponse> list(IssueStatus status, int page, int size) {
        String statusName = status == null ? null : status.name();
        int pageSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
        int pageNo = Math.max(page, 0);
        long total = qualityMapper.countIssues(statusName);
        List<QualityIssueResponse> content = qualityMapper.findIssues(statusName, (long) pageNo * pageSize, pageSize)
                .stream().map(row -> QualityIssueResponse.of(row, List.of())).toList();
        return new PageResponse<>(content, pageNo, pageSize, total, (int) Math.ceil((double) total / pageSize));
    }

    /** 리콜 대상: OPEN이거나 SCRAP으로 종료된 이슈의 LOT이 들어간 차량(중복 제거). */
    @Transactional(readOnly = true)
    public PageResponse<RecallResponse> recalls(int page, int size) {
        int pageSize = Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
        int pageNo = Math.max(page, 0);
        long total = qualityMapper.countRecalls();
        List<RecallResponse> content = qualityMapper.findRecalls((long) pageNo * pageSize, pageSize)
                .stream().map(RecallResponse::of).toList();
        return new PageResponse<>(content, pageNo, pageSize, total, (int) Math.ceil((double) total / pageSize));
    }
}
