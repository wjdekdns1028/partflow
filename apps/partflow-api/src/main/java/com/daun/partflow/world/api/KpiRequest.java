package com.daun.partflow.world.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 시뮬레이터가 가상 정각마다 보내는 실적(FR-KPI-12). 금액은 가상의 원 단위다.
 * 부품다있소는 이 값을 계산하거나 저장하지 않고 3D 월드로 전하기만 한다.
 */
public record KpiRequest(
        @NotBlank @Pattern(regexp = "PARTFLOW|BASELINE") String mode,
        long seed,
        @Min(0) long revenue,
        @NotNull @Min(0) Double lineStopHours,
        @Min(0) long avgInventoryValue,
        @Min(0) int recallCount,
        long profit) {
}
