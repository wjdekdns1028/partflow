package com.daun.mockerp;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 장애 주입 설정 API (요구사항 7.4). 설정을 바꾸면 키별 시도 횟수도 초기화된다. */
@RestController
@RequestMapping("/erp/admin/faults")
public class FaultController {

    private final FaultInjector faultInjector;

    public FaultController(FaultInjector faultInjector) {
        this.faultInjector = faultInjector;
    }

    @PutMapping
    public ResponseEntity<Map<String, Object>> configure(@RequestBody FaultSettings settings) {
        try {
            faultInjector.configure(settings);
        } catch (IllegalArgumentException e) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("code", "INVALID_FAULT_SETTINGS");
            error.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
        return ResponseEntity.ok(toMap(faultInjector.settings()));
    }

    @GetMapping
    public Map<String, Object> current() {
        return toMap(faultInjector.settings());
    }

    private static Map<String, Object> toMap(FaultSettings s) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("failRate", s.failRate());
        map.put("mode", s.mode());
        map.put("latencyMs", s.latencyMs());
        map.put("seed", s.seed());
        return map;
    }
}
