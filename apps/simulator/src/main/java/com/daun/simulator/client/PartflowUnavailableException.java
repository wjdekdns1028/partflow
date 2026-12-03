package com.daun.simulator.client;

/** 재시도까지 했는데도 부품다있소가 5xx를 주거나 연결되지 않는다. 엔진은 시계를 멈춘다(5.6). */
public class PartflowUnavailableException extends RuntimeException {

    public PartflowUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
