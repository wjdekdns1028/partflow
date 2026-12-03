package com.daun.partflow.production.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** 생산된 차 한 대. VIN(차대번호)으로 식별한다. */
@Entity
@Table(name = "vehicle")
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String vin;

    /** 전체 생산 순번(1부터). VIN의 순번과 같다. */
    @Column(nullable = false, unique = true)
    private int seq;

    @Column(name = "spec_id", nullable = false)
    private Long specId;

    @Column(name = "production_plan_id", nullable = false)
    private Long productionPlanId;

    @Column(name = "produced_at", nullable = false)
    private LocalDateTime producedAt;

    protected Vehicle() {
    }

    public static Vehicle produced(String vin, int seq, Long specId, Long productionPlanId, LocalDateTime producedAt) {
        Vehicle vehicle = new Vehicle();
        vehicle.vin = vin;
        vehicle.seq = seq;
        vehicle.specId = specId;
        vehicle.productionPlanId = productionPlanId;
        vehicle.producedAt = producedAt;
        return vehicle;
    }

    /**
     * VIN: KDA1 + 사양 글자 + 6자리 순번(요구사항 3.2).
     * 사양 글자는 사양 코드의 '-' 뒤 첫 글자다(DA1-STD → S, DA1-PRM → P).
     */
    public static String vinOf(String specCode, int sequence) {
        int dash = specCode.indexOf('-');
        char letter = dash >= 0 && dash + 1 < specCode.length()
                ? Character.toUpperCase(specCode.charAt(dash + 1)) : 'X';
        return "KDA1" + letter + String.format("%06d", sequence);
    }

    public Long getId() {
        return id;
    }

    public String getVin() {
        return vin;
    }

    public int getSeq() {
        return seq;
    }

    public Long getSpecId() {
        return specId;
    }

    public Long getProductionPlanId() {
        return productionPlanId;
    }

    public LocalDateTime getProducedAt() {
        return producedAt;
    }
}
