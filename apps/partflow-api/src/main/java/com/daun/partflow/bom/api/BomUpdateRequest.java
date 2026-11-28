package com.daun.partflow.bom.api;

import jakarta.validation.constraints.Min;
import java.time.LocalDate;

/** 수량과 종료일만 수정할 수 있다. */
public record BomUpdateRequest(@Min(1) int qtyPer, LocalDate validTo) {
}
