package com.daun.partflow.bom.infra;

/** 역전개 재귀 조회의 한 행. 조회한 품목에서 상위 품목까지의 경로 하나에 해당한다. */
public class WhereUsedRow {

    private int level;
    private String itemCode;
    private String name;
    private String itemType;
    private int qtyPer;
    private long totalQty;
    private String optionCode;
    private String path;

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

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }
}
