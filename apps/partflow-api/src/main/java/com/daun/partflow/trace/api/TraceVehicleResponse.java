package com.daun.partflow.trace.api;

import com.daun.partflow.trace.infra.TraceMapper.VehicleRow;
import java.time.LocalDateTime;

/** 정방향 추적의 한 행: 이 LOT이 들어간 차량과 투입 수량. */
public record TraceVehicleResponse(String vin, String specCode, LocalDateTime producedAt, int qty) {

    public static TraceVehicleResponse of(VehicleRow row) {
        return new TraceVehicleResponse(row.vin(), row.specCode(), row.producedAt(), row.qty());
    }
}
