package com.daun.partflow.purchase.api;

import com.daun.partflow.purchase.infra.PurchaseMapper.PoRow;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** shippableQty는 출하 가능 잔량(qty − receivedQty − 운송 중 수량)이다. */
public record PurchaseOrderResponse(String poNo, String supplierCode, String itemCode, int qty, int receivedQty,
        int shippableQty, BigDecimal unitPrice, String status, boolean urgent, boolean late,
        LocalDateTime orderBy, LocalDateTime needBy) {

    public static PurchaseOrderResponse of(PoRow row) {
        return new PurchaseOrderResponse(row.poNo(), row.supplierCode(), row.itemCode(), row.qty(),
                row.receivedQty(), row.shippableQty(), row.unitPrice(), row.status(), row.urgent(), row.late(),
                row.orderBy(), row.needBy());
    }
}
