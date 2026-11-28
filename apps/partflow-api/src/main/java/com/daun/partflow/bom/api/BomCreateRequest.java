package com.daun.partflow.bom.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** optionCode가 없으면 공통, validTo가 없으면 9999-12-31. */
public record BomCreateRequest(
        @NotBlank String parentItemCode,
        @NotBlank String childItemCode,
        @Min(1) int qtyPer,
        @Size(max = 20) String optionCode,
        @NotNull LocalDate validFrom,
        LocalDate validTo) {
}
