package com.daun.partflow.quality.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** 정비 클레임: 출고된 차의 어떤 부품에 문제가 있었다는 정비소의 신고. LOT을 특정하지 못하면 lot_id는 비운다. */
@Entity
@Table(name = "service_claim")
public class ServiceClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "vehicle_id", nullable = false)
    private Long vehicleId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "lot_id")
    private Long lotId;

    @Column(nullable = false, length = 200)
    private String symptom;

    @Column(name = "claimed_at", nullable = false)
    private LocalDateTime claimedAt;

    protected ServiceClaim() {
    }

    public static ServiceClaim of(Long vehicleId, Long itemId, Long lotId, String symptom, LocalDateTime claimedAt) {
        ServiceClaim claim = new ServiceClaim();
        claim.vehicleId = vehicleId;
        claim.itemId = itemId;
        claim.lotId = lotId;
        claim.symptom = symptom;
        claim.claimedAt = claimedAt;
        return claim;
    }

    public Long getId() {
        return id;
    }

    public Long getLotId() {
        return lotId;
    }

    public LocalDateTime getClaimedAt() {
        return claimedAt;
    }
}
