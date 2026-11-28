package com.daun.partflow.mrp.batch;

/** 자동 발주를 할 수 없는 데이터 문제. 메시지가 mrp_run.last_error에 남는다. */
public class MrpReleaseException extends RuntimeException {

    public MrpReleaseException(String message) {
        super(message);
    }
}
