package com.daun.partflow.clock.domain;

import java.time.LocalDateTime;

/** 시계가 갱신됐다는 앱 내부 이벤트. WebSocket CLOCK 방송은 M6에서 이 이벤트에 붙인다. */
public record ClockTickedEvent(LocalDateTime simTime, int speed) {
}
