package com.daun.partflow.bom.domain;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * BOM 순환 참조와 최대 깊이 검사. DB에 의존하지 않는 순수 클래스다(FR-BOM-03).
 *
 * <p>새 연결(부모 → 자식)을 등록하기 전에 부른다. 기존 BOM에는 순환이 없다고 가정한다
 * (모든 등록이 이 검사를 거치므로).
 */
public final class BomCycleChecker {

    /** 최상위 품목을 레벨 0으로 셌을 때 가장 깊은 품목이 가질 수 있는 레벨. */
    public static final int MAX_DEPTH = 10;

    private BomCycleChecker() {
    }

    public static void check(Collection<BomEdge> existingEdges, Long parentId, Long childId) {
        if (parentId.equals(childId)) {
            throw new BusinessException(ErrorCode.BOM_CYCLE, "부모와 자식이 같은 품목입니다");
        }

        Map<Long, Set<Long>> childrenOf = new HashMap<>();
        Map<Long, Set<Long>> parentsOf = new HashMap<>();
        for (BomEdge edge : existingEdges) {
            childrenOf.computeIfAbsent(edge.parentId(), id -> new HashSet<>()).add(edge.childId());
            parentsOf.computeIfAbsent(edge.childId(), id -> new HashSet<>()).add(edge.parentId());
        }

        // 새 자식에서 아래로 펼쳤을 때 부모가 나오면, 새 연결이 고리를 닫는다.
        if (reaches(childId, parentId, childrenOf)) {
            throw new BusinessException(ErrorCode.BOM_CYCLE);
        }

        // 새 연결을 지나는 가장 긴 경로의 끝 레벨 = 부모의 레벨 + 1 + 자식 아래 단계 수
        int parentLevel = longest(parentId, parentsOf, new HashMap<>());
        int childHeight = longest(childId, childrenOf, new HashMap<>());
        int deepestLevel = parentLevel + 1 + childHeight;
        if (deepestLevel > MAX_DEPTH) {
            throw new BusinessException(ErrorCode.BOM_TOO_DEEP,
                    "BOM 깊이가 " + deepestLevel + "이 되어 최대 깊이 " + MAX_DEPTH + "을 넘습니다");
        }
    }

    private static boolean reaches(Long from, Long target, Map<Long, Set<Long>> childrenOf) {
        Deque<Long> stack = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        stack.push(from);
        while (!stack.isEmpty()) {
            Long current = stack.pop();
            if (current.equals(target)) {
                return true;
            }
            if (seen.add(current)) {
                childrenOf.getOrDefault(current, Set.of()).forEach(stack::push);
            }
        }
        return false;
    }

    /** start에서 next 방향으로 갈 수 있는 가장 긴 경로의 단계 수. 순환이 없을 때만 부른다. */
    private static int longest(Long start, Map<Long, Set<Long>> next, Map<Long, Integer> memo) {
        Integer known = memo.get(start);
        if (known != null) {
            return known;
        }
        int steps = 0;
        for (Long neighbor : next.getOrDefault(start, Set.of())) {
            steps = Math.max(steps, longest(neighbor, next, memo) + 1);
        }
        memo.put(start, steps);
        return steps;
    }
}
