package com.daun.partflow.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 재고 변동 이력. 모든 재고 변동은 여기에 한 줄씩 남긴다(입고 +, 출고 −). */
@Entity
@Table(name = "inventory_tx")
@EntityListeners(AuditingEntityListener.class)
public class InventoryTx {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "lot_id")
    private Long lotId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(name = "tx_type", nullable = false)
    private TxType txType;

    @Column(nullable = false)
    private int qty;

    @Column(name = "ref_type", nullable = false, length = 20)
    private String refType;

    @Column(name = "ref_id", nullable = false)
    private Long refId;

    @Column(name = "business_at", nullable = false)
    private LocalDateTime businessAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected InventoryTx() {
    }

    /** 입고 이력. 참조는 입고(goods_receipt)다. */
    public static InventoryTx goodsReceipt(Long itemId, Long lotId, int qty, Long goodsReceiptId,
            LocalDateTime businessAt) {
        InventoryTx tx = new InventoryTx();
        tx.itemId = itemId;
        tx.lotId = lotId;
        tx.txType = TxType.GR;
        tx.qty = qty;
        tx.refType = "GR";
        tx.refId = goodsReceiptId;
        tx.businessAt = businessAt;
        return tx;
    }

    /** 생산 투입 이력(출고는 음수). 참조는 차량이다. */
    public static InventoryTx issue(Long itemId, Long lotId, int qty, Long vehicleId, LocalDateTime businessAt) {
        InventoryTx tx = new InventoryTx();
        tx.itemId = itemId;
        tx.lotId = lotId;
        tx.txType = TxType.ISSUE;
        tx.qty = -qty;
        tx.refType = "VEHICLE";
        tx.refId = vehicleId;
        tx.businessAt = businessAt;
        return tx;
    }

    /** 조정 이력(격리로 빼면 음수, 복원으로 되돌리면 양수). 참조는 품질 이슈다. */
    public static InventoryTx adjust(Long itemId, Long lotId, int signedQty, Long qualityIssueId,
            LocalDateTime businessAt) {
        InventoryTx tx = new InventoryTx();
        tx.itemId = itemId;
        tx.lotId = lotId;
        tx.txType = TxType.ADJUST;
        tx.qty = signedQty;
        tx.refType = "QI";
        tx.refId = qualityIssueId;
        tx.businessAt = businessAt;
        return tx;
    }

    public Long getId() {
        return id;
    }

    public Long getItemId() {
        return itemId;
    }

    public Long getLotId() {
        return lotId;
    }

    public TxType getTxType() {
        return txType;
    }

    public int getQty() {
        return qty;
    }
}
