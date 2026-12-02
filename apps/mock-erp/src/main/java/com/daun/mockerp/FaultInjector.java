package com.daun.mockerp;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/** 현재 장애 설정과 키별 시도 횟수(메모리). 설정을 바꾸면 횟수를 초기화한다. */
@Component
public class FaultInjector {

    /** 이번 요청에 대한 판정. attempt는 그 멱등키로 온 몇 번째 요청인지(1부터). */
    public record Decision(int attempt, boolean fail, FaultMode mode, int latencyMs) {
    }

    private volatile FaultSettings settings = FaultSettings.none();
    private final Map<String, AtomicInteger> attempts = new ConcurrentHashMap<>();

    public Decision decide(String idempotencyKey) {
        int attempt = attempts.computeIfAbsent(idempotencyKey, key -> new AtomicInteger()).incrementAndGet();
        FaultSettings current = settings;
        boolean fail = FaultDecider.shouldFail(current.seed(), idempotencyKey, attempt, current.failRate());
        return new Decision(attempt, fail, current.mode(), current.latencyMs());
    }

    public void configure(FaultSettings newSettings) {
        newSettings.validate();
        this.settings = newSettings;
        this.attempts.clear();
    }

    public FaultSettings settings() {
        return settings;
    }
}
