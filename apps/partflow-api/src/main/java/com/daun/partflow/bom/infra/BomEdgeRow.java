package com.daun.partflow.bom.infra;

/** BOM 한 행과 자식 품목 정보. 메모리 전개(8.2 비교용)가 쓴다. */
public record BomEdgeRow(Long bomId, Long parentItemId, Long childItemId, int qtyPer, String optionCode,
        String itemCode, String name, String itemType) {
}
