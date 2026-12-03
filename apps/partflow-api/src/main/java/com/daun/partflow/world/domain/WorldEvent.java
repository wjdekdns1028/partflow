package com.daun.partflow.world.domain;

import java.time.LocalDateTime;
import java.util.Map;

/** 3D 월드로 보내는 이벤트 봉투(요구사항 6.4). */
public record WorldEvent(String eventId, String type, LocalDateTime simTime, Map<String, Object> payload) {
}
