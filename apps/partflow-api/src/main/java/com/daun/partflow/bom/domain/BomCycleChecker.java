package com.daun.partflow.bom.domain;

import java.util.Collection;

/** BOM 순환 참조와 최대 깊이 검사. DB에 의존하지 않는 순수 클래스다(FR-BOM-03). */
public final class BomCycleChecker {

    public static final int MAX_DEPTH = 10;

    private BomCycleChecker() {
    }

    public static void check(Collection<BomEdge> existingEdges, Long parentId, Long childId) {
        throw new UnsupportedOperationException("아직 구현하지 않음");
    }
}
