package com.daun.partflow.inventory.infra;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 재고·LOT 조회. SQL은 resources/mapper/InventoryMapper.xml. */
@Mapper
public interface InventoryMapper {

    record InventoryRow(String itemCode, String itemName, int onHandQty) {
    }

    record LotRow(String lotNo, String itemCode, String supplierCode, int receivedQty, int remainingQty,
            String status, LocalDateTime receivedAt) {
    }

    record UsageRow(String itemCode, long qty) {
    }

    /** 품목별 출고(ISSUE) 수량 합. 기간은 from 이상 to 미만이다. */
    List<UsageRow> findUsage(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    List<InventoryRow> findInventory(@Param("offset") long offset, @Param("limit") int limit);

    long countInventory();

    List<LotRow> findLots(@Param("itemId") Long itemId, @Param("status") String status,
            @Param("offset") long offset, @Param("limit") int limit);

    long countLots(@Param("itemId") Long itemId, @Param("status") String status);
}
