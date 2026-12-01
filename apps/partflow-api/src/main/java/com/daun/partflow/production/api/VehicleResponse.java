package com.daun.partflow.production.api;

import java.time.LocalDateTime;
import java.util.List;

/** 생산 응답(요구사항 7.2). lots는 이 차에 들어간 LOT과 수량이다. 같은 품목이 여러 LOT일 수 있다. */
public record VehicleResponse(String vin, String specCode, String planNo, LocalDateTime producedAt,
        List<UsedLot> lots) {

    public record UsedLot(String itemCode, String lotNo, int qty) {
    }
}
