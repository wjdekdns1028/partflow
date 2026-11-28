package com.daun.partflow.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** LOT: 함께 입고된 부품 묶음. 어느 협력사가 언제 납품했는지 추적하는 단위다. */
@Entity
@Table(name = "lot")
public class Lot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "lot_no", nullable = false, unique = true, length = 30)
    private String lotNo;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "supplier_id")
    private Long supplierId;

    @Column(name = "goods_receipt_id")
    private Long goodsReceiptId;

    @Column(name = "received_qty", nullable = false)
    private int receivedQty;

    @Column(name = "remaining_qty", nullable = false)
    private int remainingQty;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private LotStatus status;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    protected Lot() {
    }

    /** 입고로 생긴 LOT. 합격 수량만큼 AVAILABLE로 만든다. */
    public static Lot received(String lotNo, Long itemId, Long supplierId, Long goodsReceiptId, int qty,
            LocalDateTime receivedAt) {
        Lot lot = new Lot();
        lot.lotNo = lotNo;
        lot.itemId = itemId;
        lot.supplierId = supplierId;
        lot.goodsReceiptId = goodsReceiptId;
        lot.receivedQty = qty;
        lot.remainingQty = qty;
        lot.status = LotStatus.AVAILABLE;
        lot.receivedAt = receivedAt;
        return lot;
    }

    public Long getId() {
        return id;
    }

    public String getLotNo() {
        return lotNo;
    }

    public Long getItemId() {
        return itemId;
    }

    public Long getSupplierId() {
        return supplierId;
    }

    public Long getGoodsReceiptId() {
        return goodsReceiptId;
    }

    public int getReceivedQty() {
        return receivedQty;
    }

    public int getRemainingQty() {
        return remainingQty;
    }

    public LotStatus getStatus() {
        return status;
    }

    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }
}
