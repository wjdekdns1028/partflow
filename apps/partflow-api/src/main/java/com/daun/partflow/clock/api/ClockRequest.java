package com.daun.partflow.clock.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record ClockRequest(@NotNull LocalDateTime simTime, @Min(0) int speed) {
}
