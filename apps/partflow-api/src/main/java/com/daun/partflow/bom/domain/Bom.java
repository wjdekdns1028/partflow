package com.daun.partflow.bom.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Objects;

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

    public static Bom create(Long parentItemId, Long childItemId, int qtyPer, String optionCode,
            LocalDate validFrom, LocalDate validTo) {
        Bom bom = new Bom();
        bom.parentItemId = parentItemId;
        bom.childItemId = childItemId;
        bom.qtyPer = qtyPer;
        bom.optionCode = optionCode;
        bom.validFrom = validFrom;
        bom.validTo = validTo == null ? OPEN_END : validTo;
        return bom;
    }

    /** 수량과 종료일만 바꿀 수 있다. 부모·자식·옵션을 바꾸려면 삭제 후 다시 등록한다. */
    public void change(int qtyPer, LocalDate validTo) {
        this.qtyPer = qtyPer;
        this.validTo = validTo == null ? OPEN_END : validTo;
    }

    /**
     * 같은 부모·자식·옵션에서 유효기간이 겹치는지(FR-BOM-02).
     * 기간은 [validFrom, validTo) 이므로 한쪽의 종료일과 다른 쪽의 시작일이 같으면 겹치지 않는다.
     */
    public boolean overlaps(String optionCode, LocalDate validFrom, LocalDate validTo) {
        return Objects.equals(this.optionCode, optionCode)
                && this.validFrom.isBefore(validTo)
                && validFrom.isBefore(this.validTo);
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
