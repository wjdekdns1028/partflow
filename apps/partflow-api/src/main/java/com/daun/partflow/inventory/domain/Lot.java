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

    /** 생산 투입: 잔량을 줄이고, 0이 되면 DEPLETED. AVAILABLE LOT에서만 쓸 수 있다. */
    public void consume(int qty) {
        if (status != LotStatus.AVAILABLE) {
            throw new IllegalStateException("LOT " + lotNo + "은(는) " + status + " 상태라 쓸 수 없습니다");
        }
        if (qty <= 0 || qty > remainingQty) {
            throw new IllegalStateException("LOT " + lotNo + "의 잔량 " + remainingQty + "에서 " + qty + "을(를) 쓸 수 없습니다");
        }
        remainingQty -= qty;
        if (remainingQty == 0) {
            status = LotStatus.DEPLETED;
        }
    }

    /** 불량 등록: AVAILABLE → QUARANTINED. 잔량은 그대로 두고 생산에서 뺀다. */
    public void quarantine() {
        if (status != LotStatus.AVAILABLE) {
            throw new IllegalStateException("LOT " + lotNo + "은(는) " + status + " 상태라 격리할 수 없습니다");
        }
        status = LotStatus.QUARANTINED;
    }

    /** 폐기: 격리 중인 LOT의 잔량을 0으로 하고 DEPLETED. */
    public void scrap() {
        requireQuarantined("폐기");
        remainingQty = 0;
        status = LotStatus.DEPLETED;
    }

    /** 복원: 격리 중인 LOT을 다시 AVAILABLE로. */
    public void release() {
        requireQuarantined("복원");
        status = LotStatus.AVAILABLE;
    }

    private void requireQuarantined(String action) {
        if (status != LotStatus.QUARANTINED) {
            throw new IllegalStateException("LOT " + lotNo + "은(는) " + status + " 상태라 " + action + "할 수 없습니다");
        }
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
