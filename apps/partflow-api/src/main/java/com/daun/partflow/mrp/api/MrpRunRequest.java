package com.daun.partflow.mrp.api;

/** runNo가 없으면 새 실행, 있으면 그 FAILED 실행을 재시작한다. */
public record MrpRunRequest(String runNo) {
}
