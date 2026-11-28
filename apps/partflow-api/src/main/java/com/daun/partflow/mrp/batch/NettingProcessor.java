package com.daun.partflow.mrp.batch;

import com.daun.partflow.mrp.domain.ItemPlanningData;
import com.daun.partflow.mrp.domain.MrpCalculator;
import com.daun.partflow.mrp.domain.MrpLine;
import com.daun.partflow.mrp.infra.MrpRows.NettedRow;
import com.daun.partflow.mrp.infra.MrpRows.NettingInput;
import java.time.LocalDateTime;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Step 2의 계산 부분: 품목 하나를 MrpCalculator로 네팅한다(FR-MRP-03의 3~5번). */
@Component
@StepScope
public class NettingProcessor implements ItemProcessor<NettingInput, NettedRow> {

    private final LocalDateTime baseAt;

    public NettingProcessor(@Value("#{jobParameters['" + MrpJobParams.BASE_AT + "']}") String baseAt) {
        this.baseAt = LocalDateTime.parse(baseAt);
    }

    @Override
    public NettedRow process(NettingInput in) {
        ItemPlanningData item = new ItemPlanningData(in.itemId(), in.lowLevelCode(), in.leadTimeHours(),
                in.safetyStock(), in.lotSize(), in.onHand(), in.scheduledReceipt());
        MrpLine line = MrpCalculator.net(baseAt, item, in.grossReq(), in.needBy());
        return new NettedRow(in.resultId(), line.onHand(), line.scheduledReceipt(), line.safetyStock(),
                line.netReq(), line.plannedQty(), line.orderBy(), line.late());
    }
}
