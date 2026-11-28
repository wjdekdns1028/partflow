package com.daun.partflow.bom.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** BOM 한 줄: 부모 품목 1개에 자식 품목이 qty_per개 들어간다. option_code가 NULL이면 공통. */
@Entity
@Table(name = "bom")
public class Bom {

    public static final LocalDate OPEN_END = LocalDate.of(9999, 12, 31);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "parent_item_id", nullable = false)
    private Long parentItemId;

    @Column(name = "child_item_id", nullable = false)
    private Long childItemId;

    @Column(name = "qty_per", nullable = false)
    private int qtyPer;

    @Column(name = "option_code", length = 20)
    private String optionCode;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to", nullable = false)
    private LocalDate validTo;

    protected Bom() {
    }

    public Long getId() {
        return id;
    }

    public Long getParentItemId() {
        return parentItemId;
    }

    public Long getChildItemId() {
        return childItemId;
    }

    public int getQtyPer() {
        return qtyPer;
    }

    public String getOptionCode() {
        return optionCode;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }
}
