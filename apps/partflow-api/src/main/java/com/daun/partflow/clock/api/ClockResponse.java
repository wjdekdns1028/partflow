package com.daun.partflow.clock.api;

import com.daun.partflow.clock.domain.MrpTrigger;
import java.time.LocalDateTime;

/** mrp는 이번 호출로 MRP를 실행했을 때만 채워진다(실행하지 않았으면 null). */
public record ClockResponse(LocalDateTime simTime, int speed, MrpTrigger.Result mrp) {
}
