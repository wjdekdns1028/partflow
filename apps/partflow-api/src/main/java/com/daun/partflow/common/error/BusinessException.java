package com.daun.partflow.common.error;

import java.util.Map;

/** 업무 규칙 위반. GlobalExceptionHandler가 {code, message, details}로 바꾼다. */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;
    private final Map<String, Object> details;

    public BusinessException(ErrorCode code) {
        this(code, code.defaultMessage(), Map.of());
    }

    public BusinessException(ErrorCode code, String message) {
        this(code, message, Map.of());
    }

    public BusinessException(ErrorCode code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = details;
    }

    public static BusinessException notFound(String what, String key) {
        return new BusinessException(ErrorCode.NOT_FOUND, what + "을(를) 찾을 수 없습니다: " + key);
    }

    public static BusinessException invalidField(String field, String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(),
                Map.of("fields", Map.of(field, message)));
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, Object> details() {
        return details;
    }
}
