package com.daun.partflow.mrp.batch;

import com.daun.partflow.common.sequence.NumberSequence;
import com.daun.partflow.mrp.application.MrpProperties;
import com.daun.partflow.mrp.infra.MrpMapper;
import com.daun.partflow.mrp.infra.MrpRows.ReleaseCandidate;
import com.daun.partflow.purchase.domain.PurchaseOrder;
import com.daun.partflow.purchase.domain.PurchaseOrderSentEvent;
import com.daun.partflow.purchase.infra.PurchaseOrderRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.batch.core.StepContribution;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Step 3: 자동 발주(FR-MRP-06). 발주량이 있는 품목마다 기본 협력사로 발주를 만들고 곧바로 SENT로 바꾼다.
 *
 * <p>발주를 하나라도 만들기 전에 전 품목의 기본 협력사와 단가를 먼저 검사한다.
 * 하나라도 없으면 아무 발주도 만들지 않고 실패시킨다(문제 품목 코드가 last_error에 남는다).
 */
@Component
@StepScope
public class AutoReleaseTasklet implements Tasklet {

    private final MrpMapper mrpMapper;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final NumberSequence numberSequence;
    private final ApplicationEventPublisher events;
    private final MrpProperties properties;
    private final Long runId;
    private final LocalDateTime baseAt;

    public AutoReleaseTasklet(MrpMapper mrpMapper, PurchaseOrderRepository purchaseOrderRepository,
            NumberSequence numberSequence, ApplicationEventPublisher events, MrpProperties properties,
            @Value("#{jobParameters['" + MrpJobParams.RUN_ID + "']}") Long runId,
            @Value("#{jobParameters['" + MrpJobParams.BASE_AT + "']}") String baseAt) {
        this.mrpMapper = mrpMapper;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.numberSequence = numberSequence;
        this.events = events;
        this.properties = properties;
        this.runId = runId;
        this.baseAt = LocalDateTime.parse(baseAt);
    }

    @Override
    public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) {
        if (!properties.autoRelease()) {
            return RepeatStatus.FINISHED;
        }
        List<ReleaseCandidate> candidates = mrpMapper.findReleaseCandidates(runId);

        // 1) 사전 검사: 전 품목을 먼저 본다.
        List<String> missing = candidates.stream()
                .filter(c -> c.supplierId() == null || c.unitPrice() == null)
                .map(ReleaseCandidate::itemCode)
                .toList();
        if (!missing.isEmpty()) {
            throw new MrpReleaseException("기본 협력사 또는 단가가 없는 품목: " + String.join(", ", missing));
        }

        // 2) 발주 생성(CREATED) → 전송(SENT). 번호의 날짜는 기준 시각(가상 시각)의 날짜다.
        for (ReleaseCandidate c : candidates) {
            String poNo = numberSequence.next("PO", baseAt.toLocalDate(), 4);
            PurchaseOrder po = PurchaseOrder.createFromMrp(poNo, c.supplierId(), c.itemId(), c.plannedQty(),
                    c.unitPrice(), runId, c.orderBy(), c.needBy(), c.late());
            // 저장을 먼저 해서 id를 받은 뒤 전송한다. 이벤트를 받는 쪽(Outbox 적재)이 발주 id와 행을 쓴다.
            purchaseOrderRepository.save(po);
            po.send();
            purchaseOrderRepository.flush();
            events.publishEvent(po.sentEvent(c.supplierCode(), c.itemCode()));
        }
        contribution.incrementWriteCount(candidates.size());
        return RepeatStatus.FINISHED;
    }
}
