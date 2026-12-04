package com.daun.simulator.api;

import org.springframework.http.HttpStatus;

/** 제어 API가 상태 코드와 에러 코드를 정해 돌려줄 때 던진다. */
public class SimApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public SimApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
