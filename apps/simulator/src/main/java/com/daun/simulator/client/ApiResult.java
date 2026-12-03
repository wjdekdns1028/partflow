package com.daun.simulator.client;

/**
 * 부품다있소 호출 하나의 결과. 5xx와 연결 실패는 여기까지 오지 않는다(재시도 후 PartflowUnavailableException).
 *
 * @param status    HTTP 상태
 * @param body      2xx일 때의 본문(없으면 null)
 * @param errorCode 4xx일 때 부품다있소의 에러 코드(예: INSUFFICIENT_STOCK)
 */
public record ApiResult<T>(int status, T body, String errorCode, String errorMessage) {

    public static <T> ApiResult<T> ok(int status, T body) {
        return new ApiResult<>(status, body, null, null);
    }

    public static <T> ApiResult<T> failed(int status, String errorCode, String errorMessage) {
        return new ApiResult<>(status, null, errorCode, errorMessage);
    }

    public boolean ok() {
        return status >= 200 && status < 300;
    }

    public boolean hasError(String code) {
        return code.equals(errorCode);
    }
}
