package com.daun.partflow.trace.api;

import com.daun.partflow.trace.infra.TraceMapper.LotRow;
import java.time.LocalDateTime;

/** 역방향 추적의 한 행: 이 차에 들어간 품목·LOT·협력사·입고일·수량. */
public record TraceLotResponse(String itemCode, String itemName, String lotNo, String supplierCode,
        LocalDateTime receivedAt, int qty) {

    public static TraceLotResponse of(LotRow row) {
        return new TraceLotResponse(row.itemCode(), row.itemName(), row.lotNo(), row.supplierCode(),
                row.receivedAt(), row.qty());
    }
}
