package com.daun.partflow.master.api;

import com.daun.partflow.master.domain.ItemType;
import com.daun.partflow.master.domain.ProcurementType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ItemCreateRequest(
        @NotBlank @Size(max = 30) String itemCode,
        @NotBlank @Size(max = 5) String shortCode,
        @NotBlank @Size(max = 100) String name,
        @NotNull ItemType itemType,
        @NotNull ProcurementType procurementType,
        @Min(0) int leadTimeHours,
        @Min(0) int safetyStock,
        @Min(1) int lotSize,
        String defaultSupplierCode) {
}
