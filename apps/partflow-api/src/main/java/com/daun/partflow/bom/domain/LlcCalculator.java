package com.daun.partflow.bom.domain;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * LLC(Low Level Code) 계산. DB에 의존하지 않는 순수 클래스다(FR-BOM-07).
 *
 * <p>LLC는 품목이 BOM에 나타나는 가장 깊은 레벨이다. 부모가 없는 품목은 0이고,
 * 그 밖의 품목은 "부모들의 LLC 중 가장 큰 값 + 1"이다.
 */
public final class LlcCalculator {

    private LlcCalculator() {
    }

    public static Map<Long, Integer> calculate(Collection<Long> itemIds, Collection<BomEdge> edges) {
        Map<Long, Set<Long>> parentsOf = new HashMap<>();
        for (BomEdge edge : edges) {
            parentsOf.computeIfAbsent(edge.childId(), id -> new HashSet<>()).add(edge.parentId());
        }

        Map<Long, Integer> llc = new HashMap<>();
        Set<Long> visiting = new HashSet<>();
        for (Long itemId : itemIds) {
            levelOf(itemId, parentsOf, llc, visiting);
        }
        llc.keySet().retainAll(new HashSet<>(itemIds));
        return llc;
    }

    private static int levelOf(Long itemId, Map<Long, Set<Long>> parentsOf, Map<Long, Integer> memo,
            Set<Long> visiting) {
        Integer known = memo.get(itemId);
        if (known != null) {
            return known;
        }
        if (!visiting.add(itemId)) {
            throw new IllegalStateException("BOM에 순환이 있어 LLC를 계산할 수 없습니다: itemId=" + itemId);
        }
        int level = 0;
        for (Long parentId : parentsOf.getOrDefault(itemId, Set.of())) {
            level = Math.max(level, levelOf(parentId, parentsOf, memo, visiting) + 1);
        }
        visiting.remove(itemId);
        memo.put(itemId, level);
        return level;
    }
}
