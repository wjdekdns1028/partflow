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

    /** 생산 투입으로 LOT 하나에서 꺼낸 수량(양수). */
    record IssueRow(Long itemId, Long lotId, int qty) {
    }

    /**
     * 차 한 대의 출고 이력(inventory_tx ISSUE)을 한 문장으로 남긴다. 수량은 음수로 저장한다.
     * 엔티티로 한 줄씩 저장하면 줄마다 DB를 왕복해 재고 잠금을 쥔 시간이 길어진다(요구사항 8.2).
     */
    int insertIssues(@Param("rows") List<IssueRow> rows, @Param("vehicleId") Long vehicleId,
            @Param("businessAt") LocalDateTime businessAt, @Param("createdAt") LocalDateTime createdAt);

    /** 품목별 출고(ISSUE) 수량 합. 기간은 from 이상 to 미만이다. */
    List<UsageRow> findUsage(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    List<InventoryRow> findInventory(@Param("offset") long offset, @Param("limit") int limit);

    long countInventory();

    List<LotRow> findLots(@Param("itemId") Long itemId, @Param("status") String status,
            @Param("offset") long offset, @Param("limit") int limit);

    long countLots(@Param("itemId") Long itemId, @Param("status") String status);
}
