package com.daun.partflow.bom.domain;

/** BOM의 부모 → 자식 연결 하나. 순환 검사와 LLC 계산의 입력. */
public record BomEdge(Long parentId, Long childId) {
}
