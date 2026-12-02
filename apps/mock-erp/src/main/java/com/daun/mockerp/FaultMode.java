package com.daun.mockerp;

/**
 * 장애 모드.
 * ERROR_500: 저장하지 않고 500을 준다.
 * TIMEOUT: 처리(저장 또는 중복 판정)는 하고 응답만 늦게 준다("처리는 됐는데 응답을 못 받은" 상황).
 */
public enum FaultMode {
    ERROR_500, TIMEOUT
}
