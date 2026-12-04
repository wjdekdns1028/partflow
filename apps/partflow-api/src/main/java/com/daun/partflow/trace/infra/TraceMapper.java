package com.daun.partflow.trace.infra;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** LOT ↔ 차량 추적 조회(lot_consumption 기준). SQL은 resources/mapper/TraceMapper.xml. */
@Mapper
public interface TraceMapper {

    /** 정방향: 이 LOT이 들어간 차량과 그 차에 들어간 수량. */
    record VehicleRow(String vin, String specCode, LocalDateTime producedAt, int qty) {
    }

    /** 역방향: 이 차에 들어간 LOT. */
    record LotRow(String itemCode, String itemName, String lotNo, String supplierCode, LocalDateTime receivedAt,
            int qty) {
    }

    List<VehicleRow> findVehiclesByLot(@Param("lotId") Long lotId, @Param("offset") long offset,
            @Param("limit") int limit);

    long countVehiclesByLot(@Param("lotId") Long lotId);

    /** 이 LOT이 들어간 차량의 VIN(생산 순). 불량 등록 응답의 영향 차량 목록에 쓴다. */
    List<String> findVinsByLot(@Param("lotId") Long lotId, @Param("limit") int limit);

    /** 기간(from 이상 to 이하)에 생산됐고 이 품목이 들어간 차의 VIN(생산 순). */
    List<String> findVinsByItemBetween(@Param("itemId") Long itemId, @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to, @Param("limit") int limit);

    long countVehiclesByItemBetween(@Param("itemId") Long itemId, @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    List<LotRow> findLotsByVehicle(@Param("vehicleId") Long vehicleId);
}
