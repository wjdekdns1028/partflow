package com.daun.simulator.engine;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Random;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowApi;
import com.daun.simulator.client.PartflowDtos.ClockResult;
import com.daun.simulator.client.PartflowUnavailableException;
import com.daun.simulator.config.MeasureProperties;
import com.daun.simulator.config.SimProperties;

/**
 * 가상 시계와 스텝(FR-SIM-01~06, 5.6).
 *
 * <p>한 스텝 = 다음 정각까지 예약된 작업을 시각 순서로 실행 → 그 정각으로 POST /api/sim/clock.
 * 호출은 모두 동기라서, 한 스텝의 호출이 전부 응답을 받은 뒤에 다음 스텝으로 간다.
 *
 * <p>스텝과 제어 API(배속, 초기화, 수동 사건, 상태 조회)는 잠금 하나로 번갈아 실행된다. 공정 잠금을 쓰는
 * 이유: MAX 속도에서는 스텝이 쉬지 않고 이어져, 그냥 두면 제어 API가 끼어들 틈이 없다.
 */
@Component
public class SimEngine implements SimContext {

    private static final Logger log = LoggerFactory.getLogger(SimEngine.class);

    private final SimProperties properties;
    private final PartflowApi api;
    private final SimWorld world;
    private final List<Agent> agents;
    private final ReentrantLock lock = new ReentrantLock(true);
    private final TaskQueue queue = new TaskQueue();
    private final SimStats stats = new SimStats();

    private AgentRandoms randoms;
    private LocalDateTime now;
    /** 지금 실행 중인 작업의 가상 시각. 작업 밖에서는 now와 같다. */
    private LocalDateTime cursor;
    private Speed speed = Speed.PAUSED;
    private boolean initialized;
    private String stoppedReason;

    public SimEngine(SimProperties properties, PartflowApi api, SimWorld world, List<Agent> agents) {
        this.properties = properties;
        this.api = api;
        this.world = world;
        this.agents = agents;
        this.randoms = new AgentRandoms(properties.randomSeed());
        this.now = properties.startTime();
        this.cursor = now;
    }

    /**
     * 초기화(FR-SIM-05, 5.5): 메모리를 비우고, 부품다있소를 시드 상태로 되돌리고, 시각을 맞추고,
     * 에이전트를 시작한다(딜러의 첫 주문 포함). 실패하면 정지 상태로 남는다.
     */
    public void reset() {
        lock.lock();
        try {
            queue.clear();
            stats.clear();
            world.clear();
            randoms = new AgentRandoms(properties.randomSeed());
            now = properties.startTime();
            cursor = now;
            speed = Speed.PAUSED;
            initialized = false;
            stoppedReason = null;
            Speed configured = Speed.parse(properties.speed());
            try {
                ApiResult<Void> reset = api.reset();
                if (!reset.ok()) {
                    stats.inc(SimStats.ERRORS);
                    stoppedReason = "부품다있소 초기화 실패: HTTP %d %s (local 프로필인지 확인)".formatted(reset.status(),
                            reset.errorCode());
                    log.error(stoppedReason);
                    return;
                }
                checkClock(api.clock(now, configured.clockValue()));
                for (Agent agent : agents) {
                    agent.start(this);
                }
                initialized = true;
                speed = configured;
                log.info("초기화 완료: 가상 시각 {}, 배속 {}, 시드 {}", now, speed.label(), properties.randomSeed());
            } catch (PartflowUnavailableException e) {
                stop("초기화 실패", e);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 한 스텝을 실행한다.
     *
     * @return 가상 시각이 한 시간 나아갔으면 true. 정지 상태이거나 부품다있소가 응답하지 않아 멈췄으면 false
     */
    public boolean step() {
        lock.lock();
        try {
            if (!initialized || speed.paused()) {
                return false;
            }
            LocalDateTime target = now.plusHours(1);
            try {
                runTasksUntil(target);
                cursor = target;
                checkClock(api.clock(target, speed.clockValue()));
            } catch (PartflowUnavailableException e) {
                // 실패한 작업은 큐에 그대로 있다. 배속을 다시 올리면 그 작업부터 실행한다.
                cursor = now;
                stop("가상 시각 %s 스텝".formatted(target), e);
                return false;
            }
            now = target;
            stats.inc(SimStats.STEPS);
            LocalDateTime stopAt = stopAt();
            if (stopAt != null && !now.isBefore(stopAt)) {
                pauseAtStop(stopAt);
            }
            return true;
        } finally {
            lock.unlock();
        }
    }

    private void runTasksUntil(LocalDateTime target) {
        while (true) {
            TaskQueue.ScheduledTask next = queue.peek();
            if (next == null || next.at().isAfter(target)) {
                return;
            }
            cursor = next.at();
            try {
                next.task().run(next.at());
            } catch (PartflowUnavailableException e) {
                throw e;
            } catch (RuntimeException e) {
                // 시뮬레이터 자체의 오류. 그 작업만 버리고 계속 간다.
                stats.inc(SimStats.ERRORS);
                log.error("작업 실패: {} ({})", next.name(), next.at(), e);
            }
            queue.remove(next);
        }
    }

    /** 멈출 가상 시각: sim.stop-at, 없으면 시작 시각 + sim.days. 둘 다 없으면 null. */
    private LocalDateTime stopAt() {
        if (properties.stopAt() != null) {
            return properties.stopAt();
        }
        Integer days = world.measure().days();
        return days == null ? null : properties.startTime().plusDays(days);
    }

    private void pauseAtStop(LocalDateTime stopAt) {
        speed = Speed.PAUSED;
        stoppedReason = "sim.stop-at(%s)에 도달".formatted(stopAt);
        cursor = now;
        for (Agent agent : agents) {
            try {
                agent.finished(this);
            } catch (RuntimeException e) {
                stats.inc(SimStats.ERRORS);
                log.error("실행 마무리 실패: {}", agent.getClass().getSimpleName(), e);
            }
        }
        log.info("{}: 배속을 0으로 바꿉니다", stoppedReason);
        try {
            api.clock(now, 0);
        } catch (PartflowUnavailableException e) {
            log.warn("정지를 부품다있소에 알리지 못했습니다: {}", e.getMessage());
        }
    }

    /** 배속을 바꾸고 즉시 시계를 한 번 더 보낸다(FR-SIM-02). */
    public void changeSpeed(Speed newSpeed) {
        lock.lock();
        try {
            requireInitialized();
            try {
                checkClock(api.clock(now, newSpeed.clockValue()));
            } catch (PartflowUnavailableException e) {
                stop("배속 변경", e);
                throw e;
            }
            speed = newSpeed;
            stoppedReason = null;
            log.info("배속 {} (가상 시각 {})", speed.label(), now);
        } finally {
            lock.unlock();
        }
    }

    /**
     * 스텝 사이에 끼어들어 실행한다(수동 사건 등). 진행 중인 스텝이 끝난 뒤, 그때의 가상 시각으로 실행된다.
     */
    public <T> T between(Function<SimContext, T> action) {
        lock.lock();
        try {
            requireInitialized();
            cursor = now;
            return action.apply(this);
        } finally {
            lock.unlock();
        }
    }

    /** 잠금을 잡고 상태를 읽는다. */
    public <T> T read(Function<SimEngine, T> reader) {
        lock.lock();
        try {
            return reader.apply(this);
        } finally {
            lock.unlock();
        }
    }

    private void requireInitialized() {
        if (!initialized) {
            throw new IllegalStateException("초기화되지 않았습니다. POST /sim/reset을 먼저 부르세요"
                    + (stoppedReason == null ? "" : " (" + stoppedReason + ")"));
        }
    }

    private void checkClock(ApiResult<ClockResult> result) {
        if (!result.ok()) {
            error("시계 전송", result);
            return;
        }
        ClockResult body = result.body();
        if (body != null && body.mrp() != null && world.measure().mode() == MeasureProperties.Mode.BASELINE) {
            // FR-KPI-01a: 기준 방식인데 부품다있소가 MRP를 돌렸다. 두 방식이 섞인 결과를 내지 않도록 멈춘다.
            stats.inc(SimStats.ERRORS);
            speed = Speed.PAUSED;
            stoppedReason = "BASELINE 모드인데 부품다있소가 MRP를 실행했습니다(%s). partflow.mrp.enabled=false로 띄우세요"
                    .formatted(body.mrp().runNo());
            log.error(stoppedReason);
            return;
        }
        if (body != null && body.mrp() != null && "FAILED".equals(body.mrp().status())) {
            // FR-SIM-02: 로그만 남기고 계속 간다. 다음 MRP가 이어서 계산한다.
            log.warn("MRP 실패: {} (가상 시각 {})", body.mrp().runNo(), body.simTime());
        }
    }

    private void stop(String where, PartflowUnavailableException e) {
        stats.inc(SimStats.ERRORS);
        speed = Speed.PAUSED;
        stoppedReason = "%s: 부품다있소가 응답하지 않습니다 (%s)".formatted(where, e.getMessage());
        log.error("시계를 멈춥니다. {}", stoppedReason);
    }

    public Speed speed() {
        return read(engine -> speed);
    }

    public boolean initialized() {
        return read(engine -> initialized);
    }

    public String stoppedReason() {
        return read(engine -> stoppedReason);
    }

    public int pendingTasks() {
        return read(engine -> queue.size());
    }

    public SimWorld world() {
        return world;
    }

    @Override
    public LocalDateTime now() {
        return read(engine -> now);
    }

    @Override
    public void schedule(LocalDateTime at, String name, Task task) {
        lock.lock();
        try {
            queue.add(at.isBefore(cursor) ? cursor : at, name, task);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Random random(String agentName) {
        return randoms.of(agentName);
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
        stats.inc(SimStats.ERRORS);
        log.error("예상하지 못한 응답: {} → HTTP {} {} {}", what, result.status(), result.errorCode(),
                result.errorMessage());
    }
}
