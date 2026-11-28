package com.daun.partflow.common.error;

import java.util.Map;

public record ErrorResponse(String code, String message, Map<String, Object> details) {
}
