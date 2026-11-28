package com.daun.partflow.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * 품목별 현재고(창고 1곳). on_hand_qty는 항상 그 품목의 AVAILABLE LOT 잔량 합과 같아야 한다.
 * 수량은 이 엔티티의 메서드로만 바꾸고, 바꿀 때마다 inventory_tx를 남긴다.
 */
@Entity
@Table(name = "inventory")
public class Inventory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_id", nullable = false, unique = true)
    private Long itemId;

    @Column(name = "on_hand_qty", nullable = false)
    private int onHandQty;

    /** 낙관적 락 전략(8.2 비교 측정)용. 기본은 행 잠금(비관적 락)이다. */
    @Version
    @Column(nullable = false)
    private Long version;

    protected Inventory() {
    }

    /** 재고 0인 행. BUY 품목을 등록할 때 만든다. */
    public static Inventory empty(Long itemId) {
        Inventory inventory = new Inventory();
        inventory.itemId = itemId;
        inventory.onHandQty = 0;
        return inventory;
    }

    public void increase(int qty) {
        if (qty <= 0) {
            throw new IllegalArgumentException("늘릴 수량은 1 이상이어야 합니다: " + qty);
        }
        onHandQty += qty;
    }

    /** 재고를 줄인다. 음수가 되는 요청은 버그이므로 예외다(DB의 CHECK 제약이 마지막 안전장치). */
    public void decrease(int qty) {
        if (qty <= 0) {
            throw new IllegalArgumentException("줄일 수량은 1 이상이어야 합니다: " + qty);
        }
        if (qty > onHandQty) {
            throw new IllegalStateException(
                    "재고가 음수가 됩니다: itemId=" + itemId + ", 현재고=" + onHandQty + ", 요청=" + qty);
        }
        onHandQty -= qty;
    }

    public Long getId() {
        return id;
    }

    public Long getItemId() {
        return itemId;
    }

    public int getOnHandQty() {
        return onHandQty;
    }
}
