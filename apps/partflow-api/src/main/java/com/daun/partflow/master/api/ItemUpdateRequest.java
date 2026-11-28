package com.daun.partflow.master.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ItemUpdateRequest(
        @NotBlank @Size(max = 100) String name,
        @Min(0) int leadTimeHours,
        @Min(0) int safetyStock,
        @Min(1) int lotSize,
        String defaultSupplierCode) {
}
