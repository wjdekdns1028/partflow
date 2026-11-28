package com.daun.partflow.clock.api;

import com.daun.partflow.clock.application.ClockFacade;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ClockController {

    private final ClockFacade clockFacade;

    public ClockController(ClockFacade clockFacade) {
        this.clockFacade = clockFacade;
    }

    /** 시뮬레이터가 가상 정각마다 부른다. MRP가 실패해도 200이다(실패는 mrp_run에 남는다). */
    @PostMapping("/api/sim/clock")
    public ClockResponse tick(@Valid @RequestBody ClockRequest request) {
        return new ClockResponse(request.simTime(), request.speed(),
                clockFacade.tick(request.simTime(), request.speed()).orElse(null));
    }
}
