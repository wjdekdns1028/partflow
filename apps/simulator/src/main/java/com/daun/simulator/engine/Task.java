package com.daun.simulator.engine;

import java.time.LocalDateTime;

/** 예약된 작업 하나. at은 그 작업의 가상 시각이고, 부품다있소를 부를 때 X-Sim-Time으로 쓴다. */
@FunctionalInterface
public interface Task {

    void run(LocalDateTime at);
}
