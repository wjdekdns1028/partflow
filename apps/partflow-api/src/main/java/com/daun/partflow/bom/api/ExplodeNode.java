package com.daun.partflow.bom.api;

import java.util.List;

/**
 * 정전개 트리의 노드. level은 루트가 0, totalQty는 루트 1개 기준 누적 수량이다.
 * optionCode가 null이면 공통 부품이다.
 */
public record ExplodeNode(String itemCode, String name, String itemType, int level, int qtyPer, long totalQty,
        String optionCode, List<ExplodeNode> children) {
}
