package com.daun.partflow.world.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.daun.partflow.world.application.KpiBoard;
import com.daun.partflow.world.application.WorldEventBroadcaster;

import jakarta.validation.Valid;

/** 실적 전달(FR-KPI-12): 시뮬레이터가 보낸 값을 KPI 이벤트로 방송한다. DB를 쓰지 않아 트랜잭션이 없다. */
@RestController
public class KpiController {

    private final KpiBoard board;
    private final WorldEventBroadcaster broadcaster;

    public KpiController(KpiBoard board, WorldEventBroadcaster broadcaster) {
        this.board = board;
        this.broadcaster = broadcaster;
    }

    @PostMapping("/api/sim/kpi")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void kpi(@Valid @RequestBody KpiRequest request) {
        board.update(request);
        broadcaster.kpi(request);
    }
}
