package com.daun.partflow.mrp.domain;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** MRP 계산(FR-MRP-03). DB에 의존하지 않는 순수 클래스다(FR-MRP-04). */
public final class MrpCalculator {

    private MrpCalculator() {
    }

    public static List<AggregatedRequirement> aggregate(Collection<GrossRequirement> requirements) {
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }

    public static MrpLine net(LocalDateTime baseAt, ItemPlanningData item, int grossReq, LocalDateTime needBy) {
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }

    public static List<MrpLine> calculate(LocalDateTime baseAt, Collection<GrossRequirement> requirements,
            Map<Long, ItemPlanningData> items) {
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }
}
