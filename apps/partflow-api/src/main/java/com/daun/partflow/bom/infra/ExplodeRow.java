package com.daun.partflow.bom.infra;

/** 정전개 재귀 조회의 한 행. path는 루트에서 이 행까지의 bom id를 '/'로 이은 값이다. */
public class ExplodeRow {

    private String path;
    private int level;
    private String itemCode;
    private String name;
    private String itemType;
    private int qtyPer;
    private long totalQty;
    private String optionCode;
    private Long itemId;
    private String procurementType;
    private int lowLevelCode;

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public String getProcurementType() {
        return procurementType;
    }

    public void setProcurementType(String procurementType) {
        this.procurementType = procurementType;
    }

    public int getLowLevelCode() {
        return lowLevelCode;
    }

    public void setLowLevelCode(int lowLevelCode) {
        this.lowLevelCode = lowLevelCode;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public String getItemCode() {
        return itemCode;
    }

    public void setItemCode(String itemCode) {
        this.itemCode = itemCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getItemType() {
        return itemType;
    }

    public void setItemType(String itemType) {
        this.itemType = itemType;
    }

    public int getQtyPer() {
        return qtyPer;
    }

    public void setQtyPer(int qtyPer) {
        this.qtyPer = qtyPer;
    }

    public long getTotalQty() {
        return totalQty;
    }

    public void setTotalQty(long totalQty) {
        this.totalQty = totalQty;
    }

    public String getOptionCode() {
        return optionCode;
    }

    public void setOptionCode(String optionCode) {
        this.optionCode = optionCode;
    }
}
