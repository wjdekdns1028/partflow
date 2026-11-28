package com.daun.partflow.bom.api;

import com.daun.partflow.bom.infra.WhereUsedRow;

/**
 * 역전개의 한 행. 조회한 품목에서 이 상위 품목까지의 경로 하나를 뜻한다.
 * level은 직접 상위가 1, totalQty는 이 상위 품목 1개에 조회한 품목이 들어가는 수량이다.
 * qtyPer와 optionCode는 경로의 마지막 연결(이 상위 품목 바로 아래) 값이다.
 */
public record WhereUsedResponse(String itemCode, String name, String itemType, int level, int qtyPer,
        long totalQty, String optionCode, String path) {

    public static WhereUsedResponse of(WhereUsedRow row) {
        return new WhereUsedResponse(row.getItemCode(), row.getName(), row.getItemType(), row.getLevel(),
                row.getQtyPer(), row.getTotalQty(), row.getOptionCode(), row.getPath());
    }
}
