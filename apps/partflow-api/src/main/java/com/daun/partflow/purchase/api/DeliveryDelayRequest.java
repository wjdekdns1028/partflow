package com.daun.partflow.purchase.api;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record DeliveryDelayRequest(@NotNull LocalDateTime newEta) {
}
