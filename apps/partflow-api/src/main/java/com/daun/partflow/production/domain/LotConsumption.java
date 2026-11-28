package com.daun.partflow.production.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 어느 차에 어느 LOT이 몇 개 들어갔는지. 추적과 리콜의 근거다. LOT마다 한 행이다. */
@Entity
@Table(name = "lot_consumption")
public class LotConsumption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "vehicle_id", nullable = false)
    private Long vehicleId;

    @Column(name = "lot_id", nullable = false)
    private Long lotId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(nullable = false)
    private int qty;

    protected LotConsumption() {
    }

    public static LotConsumption of(Long vehicleId, Long lotId, Long itemId, int qty) {
        LotConsumption c = new LotConsumption();
        c.vehicleId = vehicleId;
        c.lotId = lotId;
        c.itemId = itemId;
        c.qty = qty;
        return c;
    }

    public Long getVehicleId() {
        return vehicleId;
    }

    public Long getLotId() {
        return lotId;
    }

    public Long getItemId() {
        return itemId;
    }

    public int getQty() {
        return qty;
    }
}
