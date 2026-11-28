package com.daun.partflow.purchase.domain;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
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

/** 납품: 협력사가 발주에 대해 보낸 트럭 한 대. delivery_no는 협력사가 붙이고 멱등키로 쓴다. */
@Entity
@Table(name = "delivery")
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "delivery_no", nullable = false, unique = true, length = 30)
    private String deliveryNo;

    @Column(name = "po_id", nullable = false)
    private Long poId;

    @Column(nullable = false)
    private int qty;

    @Column(name = "shipped_at", nullable = false)
    private LocalDateTime shippedAt;

    @Column(nullable = false)
    private LocalDateTime eta;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private DeliveryStatus status;

    protected Delivery() {
    }

    public static Delivery ship(String deliveryNo, Long poId, int qty, LocalDateTime shippedAt, LocalDateTime eta) {
        if (eta.isBefore(shippedAt)) {
            throw BusinessException.invalidField("eta", "도착 예정 시각은 출하 시각보다 이를 수 없습니다");
        }
        Delivery delivery = new Delivery();
        delivery.deliveryNo = deliveryNo;
        delivery.poId = poId;
        delivery.qty = qty;
        delivery.shippedAt = shippedAt;
        delivery.eta = eta;
        delivery.status = DeliveryStatus.IN_TRANSIT;
        return delivery;
    }

    /** 운송 중인 납품의 도착 예정 시각을 늦춘다(FR-DLV-02). */
    public void delay(LocalDateTime newEta) {
        requireInTransit("지연 처리");
        if (!newEta.isAfter(eta)) {
            throw BusinessException.invalidField("newEta", "기존 도착 예정 시각(" + eta + ")보다 늦어야 합니다");
        }
        this.eta = newEta;
    }

    /** IN_TRANSIT → ARRIVED (입고 처리). */
    public void arrive() {
        requireInTransit("입고");
        this.status = DeliveryStatus.ARRIVED;
    }

    /** 멱등 재요청 판정: 핵심 값(발주, 수량)이 처음 등록과 같은지. */
    public boolean sameAs(Long poId, int qty) {
        return this.poId.equals(poId) && this.qty == qty;
    }

    private void requireInTransit(String action) {
        if (status != DeliveryStatus.IN_TRANSIT) {
            throw new BusinessException(ErrorCode.INVALID_STATE,
                    "납품 " + deliveryNo + "은(는) " + status + " 상태라 " + action + "할 수 없습니다");
        }
    }

    public Long getId() {
        return id;
    }

    public String getDeliveryNo() {
        return deliveryNo;
    }

    public Long getPoId() {
        return poId;
    }

    public int getQty() {
        return qty;
    }

    public LocalDateTime getShippedAt() {
        return shippedAt;
    }

    public LocalDateTime getEta() {
        return eta;
    }

    public DeliveryStatus getStatus() {
        return status;
    }
}
