package com.daun.partflow.world.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.daun.partflow.world.application.WorldQueryService;

/** 3D 월드용 조회 API(요구사항 6.3, 6.6). 3D는 여기서 받은 숫자를 그대로 그린다. */
@RestController
public class WorldController {

    private final WorldQueryService worldQueryService;

    public WorldController(WorldQueryService worldQueryService) {
        this.worldQueryService = worldQueryService;
    }

    @GetMapping("/api/world/snapshot")
    public SnapshotResponse snapshot() {
        return worldQueryService.snapshot();
    }

    @GetMapping("/api/world/factory")
    public FactoryResponse factory() {
        return worldQueryService.factory();
    }

    @GetMapping("/api/world/suppliers/{code}")
    public SupplierPanelResponse supplier(@PathVariable String code) {
        return worldQueryService.supplier(code);
    }
}
