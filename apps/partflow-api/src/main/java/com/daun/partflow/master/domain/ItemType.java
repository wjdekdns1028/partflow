package com.daun.partflow.master.domain;

/** 품목 유형과 품목코드 접두사(FR-BOM-01). */
public enum ItemType {
    FG("V-"), ASSY("A-"), PART("P-");

    private final String codePrefix;

    ItemType(String codePrefix) {
        this.codePrefix = codePrefix;
    }

    public String codePrefix() {
        return codePrefix;
    }
}
