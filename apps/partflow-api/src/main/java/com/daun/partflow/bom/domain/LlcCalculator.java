package com.daun.partflow.bom.domain;

import java.util.Collection;
import java.util.Map;

/** LLC(Low Level Code) 계산. DB에 의존하지 않는 순수 클래스다(FR-BOM-07). */
public final class LlcCalculator {

    private LlcCalculator() {
    }

    public static Map<Long, Integer> calculate(Collection<Long> itemIds, Collection<BomEdge> edges) {
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }
}
