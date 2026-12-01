package com.daun.partflow.production.api;

/** specCode는 선택 항목이다. 없으면 서버가 열린 계획 중 만들 수 있는 첫 계획을 고른다. */
public record VehicleRequest(String specCode) {
}
