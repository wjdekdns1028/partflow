package com.daun.partflow.master.domain;

import com.daun.partflow.common.error.BusinessException;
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
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "item")
@EntityListeners(AuditingEntityListener.class)
public class Item {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_code", nullable = false, unique = true, length = 30)
    private String itemCode;

    @Column(name = "short_code", nullable = false, length = 5)
    private String shortCode;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(name = "item_type", nullable = false)
    private ItemType itemType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(name = "procurement_type", nullable = false)
    private ProcurementType procurementType;

    @Column(name = "lead_time_hours", nullable = false)
    private int leadTimeHours;

    @Column(name = "safety_stock", nullable = false)
    private int safetyStock;

    @Column(name = "lot_size", nullable = false)
    private int lotSize;

    @Column(name = "low_level_code", nullable = false)
    private int lowLevelCode;

    @Column(name = "default_supplier_id")
    private Long defaultSupplierId;

    @Column(nullable = false)
    private boolean active;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Item() {
    }

    /** 품목을 새로 만든다. 품목코드는 유형별 접두사(FG V-, ASSY A-, PART P-)로 시작해야 한다. */
    public static Item create(String itemCode, String shortCode, String name, ItemType itemType,
            ProcurementType procurementType, int leadTimeHours, int safetyStock, int lotSize,
            Long defaultSupplierId) {
        if (!itemCode.startsWith(itemType.codePrefix())) {
            throw BusinessException.invalidField("itemCode",
                    itemType + " 품목코드는 " + itemType.codePrefix() + "로 시작해야 합니다");
        }
        Item item = new Item();
        item.itemCode = itemCode;
        item.shortCode = shortCode;
        item.name = name;
        item.itemType = itemType;
        item.procurementType = procurementType;
        item.leadTimeHours = leadTimeHours;
        item.safetyStock = safetyStock;
        item.lotSize = lotSize;
        item.lowLevelCode = 0;
        item.defaultSupplierId = defaultSupplierId;
        item.active = true;
        return item;
    }

    /** 코드·유형은 바꿀 수 없다. 이름과 계획 값만 수정한다. */
    public void update(String name, int leadTimeHours, int safetyStock, int lotSize, Long defaultSupplierId) {
        this.name = name;
        this.leadTimeHours = leadTimeHours;
        this.safetyStock = safetyStock;
        this.lotSize = lotSize;
        this.defaultSupplierId = defaultSupplierId;
    }

    public void deactivate() {
        this.active = false;
    }

    public void changeLowLevelCode(int lowLevelCode) {
        this.lowLevelCode = lowLevelCode;
    }

    public Long getId() {
        return id;
    }

    public String getItemCode() {
        return itemCode;
    }

    public String getShortCode() {
        return shortCode;
    }

    public String getName() {
        return name;
    }

    public ItemType getItemType() {
        return itemType;
    }

    public ProcurementType getProcurementType() {
        return procurementType;
    }

    public int getLeadTimeHours() {
        return leadTimeHours;
    }

    public int getSafetyStock() {
        return safetyStock;
    }

    public int getLotSize() {
        return lotSize;
    }

    public int getLowLevelCode() {
        return lowLevelCode;
    }

    public Long getDefaultSupplierId() {
        return defaultSupplierId;
    }

    public boolean isActive() {
        return active;
    }
}
