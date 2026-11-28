package com.daun.partflow.purchase.infra;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 발주 조회(협력사·품목 코드와 출하 가능 잔량을 붙인다). SQL은 resources/mapper/PurchaseMapper.xml. */
@Mapper
public interface PurchaseMapper {

    /** shippableQty = qty − received_qty − 운송 중(IN_TRANSIT) 수량. */
    record PoRow(String poNo, String supplierCode, String itemCode, int qty, int receivedQty, int shippableQty,
            BigDecimal unitPrice, String status, boolean urgent, boolean late, LocalDateTime orderBy,
            LocalDateTime needBy) {
    }

    List<PoRow> findOrders(@Param("supplierId") Long supplierId, @Param("statuses") List<String> statuses,
            @Param("itemId") Long itemId, @Param("offset") long offset, @Param("limit") int limit);

    long countOrders(@Param("supplierId") Long supplierId, @Param("statuses") List<String> statuses,
            @Param("itemId") Long itemId);

    PoRow findByPoNo(@Param("poNo") String poNo);
}
