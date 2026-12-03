package com.daun.simulator.engine;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Random;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowApi;
import com.daun.simulator.config.SimProperties;

/** 가상 시계와 스텝(FR-SIM-01~06). */
public class SimEngine implements SimContext {

    private final SimProperties properties;
    private final PartflowApi api;
    private final SimWorld world;
    private final List<Agent> agents;
    private final TaskQueue queue = new TaskQueue();
    private final SimStats stats = new SimStats();
    private LocalDateTime now;

    public SimEngine(SimProperties properties, PartflowApi api, SimWorld world, List<Agent> agents) {
        this.properties = properties;
        this.api = api;
        this.world = world;
        this.agents = agents;
        this.now = properties.startTime();
    }

    public synchronized void reset() {
        // TODO 구현 전
    }

    public synchronized boolean step() {
        return false;   // TODO 구현 전
    }

    public synchronized void changeSpeed(Speed speed) {
        // TODO 구현 전
    }

    public synchronized Speed speed() {
        return Speed.PAUSED;
    }

    public synchronized boolean initialized() {
        return false;
    }

    public synchronized String stoppedReason() {
        return null;
    }

    public synchronized int pendingTasks() {
        return queue.size();
    }

    @Override
    public synchronized LocalDateTime now() {
        return now;
    }

    @Override
    public void schedule(LocalDateTime at, String name, Task task) {
        queue.add(at, name, task);
    }

    @Override
    public Random random(String agentName) {
        return new Random();
    }

    @Override
    public PartflowApi api() {
        return api;
    }

    @Override
    public SimStats stats() {
        return stats;
    }

    @Override
    public void error(String what, ApiResult<?> result) {
    }
}
