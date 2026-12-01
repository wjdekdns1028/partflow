package com.daun.partflow.quality.domain;

/** 불량을 알게 된 경로: 입고 검사, 정비 클레임, 협력사 통보, 생산 라인. */
public enum IssueSource {
    INSPECTION, SERVICE_CLAIM, SUPPLIER_NOTICE, LINE
}
