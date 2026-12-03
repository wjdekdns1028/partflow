package com.daun.simulator.api;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.LineStatus;
import com.daun.simulator.client.PartflowUnavailableException;
import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.Speed;

/** 제어 API(5.5). 3D 월드의 배속·사건 버튼이 부른다. */
@RestController
public class SimController {

    private final SimEngine engine;

    public SimController(SimEngine engine) {
        this.engine = engine;
    }

    @GetMapping("/sim/state")
    public SimState state() {
        return engine.read(this::toState);
    }

    /** {speed: 0|1|5|20}. MAX는 헤드리스 실행용이라 설정(--sim.speed=MAX)으로만 준다. */
    @PutMapping("/sim/speed")
    public SimState speed(@RequestBody Map<String, Object> request) {
        Object value = request.get("speed");
        Speed speed = Speed.parse(value == null ? null : String.valueOf(value));
        if (speed.max()) {
            throw new IllegalArgumentException("배속은 0, 1, 5, 20 중 하나여야 합니다");
        }
        engine.changeSpeed(speed);
        return state();
    }

    @PostMapping("/sim/reset")
    public SimState reset() {
        engine.reset();
        return state();
    }

    private SimState toState(SimEngine e) {
        List<SimState.SupplierStatus> suppliers = e.world().suppliers().values().stream()
                .map(s -> new SimState.SupplierStatus(s.code(), s.profile().name(), s.haltedAt(e.now()),
                        s.haltedAt(e.now()) ? s.haltedUntil() : null, e.world().inTransitOf(s.code())))
                .toList();
        return new SimState(e.now(), e.speed().label(), e.initialized(), lineStatus(e), e.pendingTasks(), suppliers,
                e.stats().get(SimStats.ERRORS), e.stats().snapshot(), e.stoppedReason());
    }

    /** 라인 상태의 기준은 부품다있소다. 조회하지 못하면 null로 둔다(상태 조회 자체는 실패시키지 않는다). */
    private LineStatus lineStatus(SimEngine e) {
        try {
            ApiResult<LineStatus> result = e.api().lineStatus();
            return result.ok() ? result.body() : null;
        } catch (PartflowUnavailableException ex) {
            return null;
        }
    }
}
