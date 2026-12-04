package com.daun.partflow.bom.application;

import com.daun.partflow.bom.api.ExplodeNode;
import com.daun.partflow.bom.infra.BomEdgeRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 메모리 전개(요구사항 8.2의 비교 측정용): 읽어 온 BOM 행 전부로 부모 → 자식 지도를 만들고 루트에서 내려간다.
 * 결과는 재귀 조회(WITH RECURSIVE)와 같다: 같은 노드, 같은 누적 수량, 같은 자식 순서(품목 코드, 옵션 순).
 */
final class MemoryBomExploder {

    /** MySQL의 정렬과 같게 옵션이 없는(NULL) 행이 먼저 온다. */
    private static final Comparator<BomEdgeRow> ORDER = Comparator.comparing(BomEdgeRow::itemCode)
            .thenComparing(BomEdgeRow::optionCode, Comparator.nullsFirst(Comparator.naturalOrder()));

    private MemoryBomExploder() {
    }

    static ExplodeNode explode(String rootCode, String rootName, String rootType, Long rootItemId,
            List<BomEdgeRow> edges, int maxDepth) {
        Map<Long, List<BomEdgeRow>> childrenOf = new HashMap<>();
        for (BomEdgeRow edge : edges) {
            childrenOf.computeIfAbsent(edge.parentItemId(), key -> new ArrayList<>()).add(edge);
        }
        ExplodeNode root = new ExplodeNode(rootCode, rootName, rootType, 0, 1, 1, null, new ArrayList<>());
        descend(root, rootItemId, 1, childrenOf, maxDepth);
        return root;
    }

    private static void descend(ExplodeNode parent, Long parentItemId, int level,
            Map<Long, List<BomEdgeRow>> childrenOf, int maxDepth) {
        List<BomEdgeRow> children = childrenOf.get(parentItemId);
        if (children == null || level > maxDepth) {
            return;
        }
        for (BomEdgeRow edge : children.stream().sorted(ORDER).toList()) {
            ExplodeNode node = new ExplodeNode(edge.itemCode(), edge.name(), edge.itemType(), level, edge.qtyPer(),
                    parent.totalQty() * edge.qtyPer(), edge.optionCode(), new ArrayList<>());
            parent.children().add(node);
            descend(node, edge.childItemId(), level + 1, childrenOf, maxDepth);
        }
    }
}
