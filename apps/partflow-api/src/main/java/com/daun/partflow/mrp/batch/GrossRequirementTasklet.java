package com.daun.partflow.mrp.batch;

import com.daun.partflow.bom.domain.BomCycleChecker;
import com.daun.partflow.bom.infra.BomMapper;
import com.daun.partflow.bom.infra.ExplodeRow;
import com.daun.partflow.mrp.application.MrpProperties;
import com.daun.partflow.mrp.domain.AggregatedRequirement;
import com.daun.partflow.mrp.domain.GrossRequirement;
import com.daun.partflow.mrp.domain.MrpCalculator;
import com.daun.partflow.mrp.infra.MrpMapper;
import com.daun.partflow.mrp.infra.MrpRows.GrossRow;
import com.daun.partflow.mrp.infra.MrpRows.PlanDemand;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.batch.core.StepContribution;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Step 1: 계획 읽기 → 사양 옵션을 적용한 정전개 → BUY 품목별 총소요 집계(FR-MRP-03의 1번).
 * 계산은 MrpCalculator가 하고, 여기서는 읽고 쓰기만 한다.
 */
@Component
@StepScope
public class GrossRequirementTasklet implements Tasklet {

    private static final int INSERT_BATCH_SIZE = 500;

    private final MrpMapper mrpMapper;
    private final BomMapper bomMapper;
    private final MrpProperties properties;
    private final Long runId;
    private final LocalDateTime baseAt;

    public GrossRequirementTasklet(MrpMapper mrpMapper, BomMapper bomMapper, MrpProperties properties,
            @Value("#{jobParameters['" + MrpJobParams.RUN_ID + "']}") Long runId,
            @Value("#{jobParameters['" + MrpJobParams.BASE_AT + "']}") String baseAt) {
        this.mrpMapper = mrpMapper;
        this.bomMapper = bomMapper;
        this.properties = properties;
        this.runId = runId;
        this.baseAt = LocalDateTime.parse(baseAt);
    }

    @Override
    public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) {
        List<PlanDemand> plans = mrpMapper.findOpenPlans(baseAt.plusHours(properties.horizonHours()));

        // 같은 사양의 계획이 여러 개면 정전개는 한 번만 한다.
        Map<Long, List<ExplodeRow>> explodedBySpec = new HashMap<>();
        Map<Long, Integer> llcByItem = new HashMap<>();
        List<GrossRequirement> requirements = new ArrayList<>();
        for (PlanDemand plan : plans) {
            List<ExplodeRow> rows = explodedBySpec.computeIfAbsent(plan.specId(), specId ->
                    bomMapper.explode(plan.fgItemId(), specId, baseAt.toLocalDate(), BomCycleChecker.MAX_DEPTH));
            for (ExplodeRow row : rows) {
                if (!"BUY".equals(row.getProcurementType())) {
                    continue;   // MAKE 품목(ASSY)은 라인에서 바로 조립하므로 소요를 잡지 않는다(MVP)
                }
                int qty = Math.toIntExact(plan.remainingQty() * row.getTotalQty());
                requirements.add(new GrossRequirement(row.getItemId(), qty, plan.dueAt()));
                llcByItem.put(row.getItemId(), row.getLowLevelCode());
            }
        }

        List<GrossRow> grossRows = new ArrayList<>();
        for (AggregatedRequirement agg : MrpCalculator.aggregate(requirements)) {
            grossRows.add(new GrossRow(agg.itemId(), llcByItem.get(agg.itemId()), agg.grossReq(), agg.needBy()));
        }
        for (int from = 0; from < grossRows.size(); from += INSERT_BATCH_SIZE) {
            mrpMapper.insertGross(runId, grossRows.subList(from, Math.min(from + INSERT_BATCH_SIZE, grossRows.size())));
        }
        contribution.incrementWriteCount(grossRows.size());
        return RepeatStatus.FINISHED;
    }
}
