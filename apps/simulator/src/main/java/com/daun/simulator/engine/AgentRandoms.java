package com.daun.simulator.engine;

import java.util.Random;

/** 에이전트별 난수(FR-SIM-04). */
public class AgentRandoms {

    private final long masterSeed;

    public AgentRandoms(long masterSeed) {
        this.masterSeed = masterSeed;
    }

    /** 그 에이전트의 난수. 같은 이름으로 여러 번 불러도 같은 난수열을 이어서 준다. */
    public Random of(String agentName) {
        return new Random();   // TODO 구현 전
    }
}
