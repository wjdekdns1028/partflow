package com.daun.simulator.engine;

/** 세계의 한 역할(딜러, 협력사 등). 초기화 때 한 번 불려 자기 일정을 예약한다. */
public interface Agent {

    /** 초기화 직후(가상 시각 = 시작 시각) 불린다. 여기서 첫 작업을 예약하거나 실행한다. */
    void start(SimContext context);

    /** sim.stop-at(또는 sim.days)에 도달해 실행이 끝났을 때 불린다. */
    default void finished(SimContext context) {
    }
}
