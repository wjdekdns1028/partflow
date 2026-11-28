package com.daun.partflow.production.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record ProductionPlanRequest(@NotBlank String specCode, @Min(1) int qty, @NotNull LocalDateTime dueAt) {
}
