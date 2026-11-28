package com.daun.partflow.mrp.domain;

import java.time.LocalDateTime;

/** 생산계획 하나가 BUY 품목 하나에 요구하는 양(남은 수량 × 누적 수량)과 그 계획의 납기. */
public record GrossRequirement(Long itemId, int qty, LocalDateTime dueAt) {
}
