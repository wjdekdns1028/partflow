package com.daun.partflow.production.api;

import java.time.LocalDateTime;

public record LineStatusResponse(String status, String reason, LocalDateTime changedAt) {
}
