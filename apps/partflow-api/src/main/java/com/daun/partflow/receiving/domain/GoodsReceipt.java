package com.daun.partflow.receiving.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** 입고: 납품 한 건을 검사해 합격·불합격 수량을 확정한 기록. 한 납품에 입고는 한 번이다. */
@Entity
@Table(name = "goods_receipt")
public class GoodsReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "gr_no", nullable = false, unique = true, length = 30)
    private String grNo;

    @Column(name = "delivery_id", nullable = false, unique = true)
    private Long deliveryId;

    @Column(name = "po_id", nullable = false)
    private Long poId;

    @Column(name = "pass_qty", nullable = false)
    private int passQty;

    @Column(name = "fail_qty", nullable = false)
    private int failQty;

    @Column(name = "lot_id")
    private Long lotId;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    /** 이 입고 직후의 재고. 멱등 재요청에 처음과 같은 값을 돌려주려고 저장한다. */
    @Column(name = "on_hand_after", nullable = false)
    private int onHandAfter;

    protected GoodsReceipt() {
    }

    public static GoodsReceipt create(String grNo, Long deliveryId, Long poId, int passQty, int failQty,
            LocalDateTime receivedAt) {
        GoodsReceipt gr = new GoodsReceipt();
        gr.grNo = grNo;
        gr.deliveryId = deliveryId;
        gr.poId = poId;
        gr.passQty = passQty;
        gr.failQty = failQty;
        gr.receivedAt = receivedAt;
        return gr;
    }

    /** 재고 반영 결과를 적는다. 합격 0건이면 lotId는 null이다. */
    public void recordStock(Long lotId, int onHandAfter) {
        this.lotId = lotId;
        this.onHandAfter = onHandAfter;
    }

    /** 멱등 재요청 판정: 핵심 값(합격·불합격 수량)이 처음 입고와 같은지. */
    public boolean sameAs(int passQty, int failQty) {
        return this.passQty == passQty && this.failQty == failQty;
    }

    public Long getId() {
        return id;
    }

    public String getGrNo() {
        return grNo;
    }

    public Long getDeliveryId() {
        return deliveryId;
    }

    public Long getPoId() {
        return poId;
    }

    public int getPassQty() {
        return passQty;
    }

    public int getFailQty() {
        return failQty;
    }

    public Long getLotId() {
        return lotId;
    }

    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }

    public int getOnHandAfter() {
        return onHandAfter;
    }
}
