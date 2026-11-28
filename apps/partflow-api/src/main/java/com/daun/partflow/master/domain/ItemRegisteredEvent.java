package com.daun.partflow.master.domain;

/**
 * 품목이 등록됐다는 앱 내부 이벤트. 등록과 같은 트랜잭션 안에서 동기로 전달된다.
 * inventory가 이 이벤트를 받아 BUY 품목의 재고 행을 만든다(master는 inventory를 모른다).
 */
public record ItemRegisteredEvent(Long itemId, String itemCode, ProcurementType procurementType) {
}
