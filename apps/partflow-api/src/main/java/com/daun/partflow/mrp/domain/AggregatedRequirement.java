package com.daun.partflow.mrp.domain;

import java.time.LocalDateTime;

/** 품목별로 합친 총소요와 필요 시각(그 품목을 쓰는 계획 중 가장 이른 납기 − 24시간). */
public record AggregatedRequirement(Long itemId, int grossReq, LocalDateTime needBy) {
}
