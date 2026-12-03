package com.daun.partflow.world.infra;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 3D 월드용 조회(스냅샷·공장 패널·협력사 패널). SQL은 resources/mapper/WorldMapper.xml. */
@Mapper
public interface WorldMapper {

    record ClockRow(LocalDateTime simTime, int speed) {
    }

    record SupplierRow(String code, String name, String status) {
    }

    /** late = eta > need_by (TRUCK_DEPARTED와 같은 기준). */
    record InTransitRow(String deliveryNo, String supplierCode, LocalDateTime shippedAt, LocalDateTime eta,
            boolean late) {
    }

    /** seq는 전체 생산 순번이다. recall은 /api/recalls와 같은 기준(FR-TRC-03)이다. */
    record VehicleRow(String vin, int seq, String specCode, LocalDateTime producedAt, boolean recall) {
    }

    record OpenIssueRow(String issueNo, String lotNo, String supplierCode) {
    }

    record StockRow(Long itemId, String itemCode, String name, int onHandQty) {
    }

    record OpenOrderRow(String poNo, String supplierCode, String itemCode, int qty, int receivedQty, String status,
            LocalDateTime needBy, boolean late) {
    }

    record DeliveryStat(long deliveryCount, long lateCount) {
    }

    record LotRow(String lotNo, String itemCode, int receivedQty, int remainingQty, String status,
            LocalDateTime receivedAt) {
    }

    record NoticeRow(String type, LocalDateTime fromAt, LocalDateTime toAt, String message) {
    }

    ClockRow findClock();

    long countVehicles();

    List<SupplierRow> findSuppliers();

    List<InTransitRow> findInTransit();

    List<VehicleRow> findRecentVehicles(@Param("limit") int limit);

    List<OpenIssueRow> findOpenIssues();

    List<StockRow> findStock();

    List<OpenOrderRow> findOpenOrders();

    DeliveryStat findDeliveryStat(@Param("supplierId") Long supplierId);

    List<LotRow> findRecentLots(@Param("supplierId") Long supplierId, @Param("limit") int limit);

    List<NoticeRow> findRecentNotices(@Param("supplierId") Long supplierId, @Param("limit") int limit);
}
