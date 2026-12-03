package com.daun.simulator.engine;

import java.time.LocalDateTime;
import java.util.Random;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowApi;

/** 에이전트가 엔진에서 쓰는 것: 예약, 난수, 부품다있소 호출, 수치 기록. */
public interface SimContext {

    /** 마지막으로 시계를 보낸 가상 시각(정각). */
    LocalDateTime now();

    /** 작업을 예약한다. 지금 실행 중인 작업의 시각보다 이르면 그 시각으로 당긴다(X-Sim-Time이 뒤로 가지 않게). */
    void schedule(LocalDateTime at, String name, Task task);

    /** 그 에이전트의 난수(FR-SIM-04). */
    Random random(String agentName);

    PartflowApi api();

    SimStats stats();

    /** 예상하지 못한 응답을 에러로 세고 로그를 남긴다. 시계는 멈추지 않는다(5.6). */
    void error(String what, ApiResult<?> result);
}
