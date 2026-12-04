package com.daun.simulator.client;

import java.util.List;
import java.util.Map;

/**
 * 부품다있소 호출 하나의 결과. 5xx와 연결 실패는 여기까지 오지 않는다(재시도 후 PartflowUnavailableException).
 *
 * @param status       HTTP 상태
 * @param body         2xx일 때의 본문(없으면 null)
 * @param errorCode    4xx일 때 부품다있소의 에러 코드(예: INSUFFICIENT_STOCK)
 * @param errorDetails 4xx일 때 에러 본문의 details(없으면 빈 맵)
 */
public record ApiResult<T>(int status, T body, String errorCode, String errorMessage,
        Map<String, Object> errorDetails) {

    public static <T> ApiResult<T> ok(int status, T body) {
        return new ApiResult<>(status, body, null, null, Map.of());
    }

    public static <T> ApiResult<T> failed(int status, String errorCode, String errorMessage) {
        return new ApiResult<>(status, null, errorCode, errorMessage, Map.of());
    }

    public static <T> ApiResult<T> failed(int status, String errorCode, String errorMessage,
            Map<String, Object> details) {
        return new ApiResult<>(status, null, errorCode, errorMessage, details == null ? Map.of() : details);
    }

    public boolean ok() {
        return status >= 200 && status < 300;
    }

    public boolean hasError(String code) {
        return code.equals(errorCode);
    }

    /** INSUFFICIENT_STOCK 응답의 details.missing에 든 품목 코드. 없으면 빈 목록. */
    public List<String> missingItems() {
        if (!(errorDetails.get("missing") instanceof List<?> missing)) {
            return List.of();
        }
        return missing.stream()
                .filter(Map.class::isInstance)
                .map(m -> String.valueOf(((Map<?, ?>) m).get("itemCode")))
                .toList();
    }
}
