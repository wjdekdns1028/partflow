package com.daun.simulator.api;

import java.util.Map;

/** 제어 API의 에러 본문. 부품다있소(7.3)와 같은 모양이다. */
public record SimErrorResponse(String code, String message, Map<String, Object> details) {

    public static SimErrorResponse of(String code, String message) {
        return new SimErrorResponse(code, message, Map.of());
    }
}
