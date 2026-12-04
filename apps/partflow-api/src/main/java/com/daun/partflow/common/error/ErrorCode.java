package com.daun.partflow.common.error;

import org.springframework.http.HttpStatus;

/** 에러 코드(요구사항 7.3). 마일스톤마다 필요한 코드를 추가한다. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다"),
    CLOCK_BACKWARD(HttpStatus.BAD_REQUEST, "업무 시각은 되돌릴 수 없습니다"),
    QTY_MISMATCH(HttpStatus.BAD_REQUEST, "수량이 맞지 않습니다"),
    BOM_CYCLE(HttpStatus.BAD_REQUEST, "BOM에 순환 참조가 생깁니다"),
    BOM_TOO_DEEP(HttpStatus.BAD_REQUEST, "BOM 깊이가 최대 깊이를 넘습니다"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "대상을 찾을 수 없습니다"),
    ITEM_IN_USE(HttpStatus.CONFLICT, "BOM에 쓰이는 품목은 비활성화할 수 없습니다"),
    BOM_OVERLAP(HttpStatus.CONFLICT, "같은 부모·자식·옵션의 유효기간이 겹칩니다"),
    INSUFFICIENT_STOCK(HttpStatus.CONFLICT, "부품이 부족합니다"),
    NO_OPEN_PLAN(HttpStatus.CONFLICT, "생산할 열린 계획이 없습니다"),
    ISSUE_ALREADY_OPEN(HttpStatus.CONFLICT, "이 LOT에는 이미 열린 품질 이슈가 있습니다"),
    INVALID_STATE(HttpStatus.CONFLICT, "지금 상태에서는 할 수 없는 처리입니다"),
    MRP_RUNNING(HttpStatus.CONFLICT, "MRP가 이미 실행 중입니다"),
    DUPLICATE_CODE(HttpStatus.CONFLICT, "이미 있는 코드입니다"),
    ITEM_INACTIVE(HttpStatus.CONFLICT, "비활성 품목은 쓸 수 없습니다"),
    ITEM_NOT_ORDERABLE(HttpStatus.CONFLICT, "발주할 수 없는 품목입니다"),
    IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT, "같은 번호로 이미 처리된 요청과 내용이 다릅니다"),
    LOCK_CONFLICT(HttpStatus.SERVICE_UNAVAILABLE, "다른 요청과 겹쳤습니다. 잠시 뒤 다시 시도하세요"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
