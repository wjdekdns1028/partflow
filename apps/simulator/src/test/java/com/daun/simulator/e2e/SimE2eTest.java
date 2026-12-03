package com.daun.simulator.e2e;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.daun.simulator.engine.SimEngine;
import com.daun.simulator.engine.SimLoop;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;

/**
 * 완주 테스트의 공통 부분(M7 완료 기준). 실제 부품다있소와 실제 MySQL에 시뮬레이터를 붙인다.
 * 통과 여부는 걸린 실제 시간이 아니라 도달한 가상 시각과 상태로 판단한다.
 */
abstract class SimE2eTest {

    static final PartflowServer partflow = PartflowServer.shared();

    @DynamicPropertySource
    static void partflowUrl(DynamicPropertyRegistry registry) {
        // 시뮬레이터 컨텍스트가 뜨기 직전이다. 앞 테스트가 남긴 이벤트를 여기서 비운다
        // (reset-on-start인 테스트는 컨텍스트가 뜨자마자 돌기 시작해서 @BeforeEach는 늦다).
        partflow.events.clear();
        registry.add("sim.partflow.base-url", partflow::baseUrl);
    }

    @Autowired
    SimEngine engine;
    @Autowired
    SimLoop loop;
    @Autowired
    SimWorld world;

    long stat(String name) {
        return engine.stats().get(name);
    }

    long errorCount() {
        return stat(SimStats.ERRORS);
    }

    static String hours(LocalDateTime from, LocalDateTime to) {
        long h = Duration.between(from, to).toHours();
        return "%d시간(%d일 %d시간)".formatted(h, h / 24, h % 24);
    }

    /** 결과를 build/reports/sim/에 남기고 표준 출력에도 찍는다. */
    static void report(String name, String text) {
        try {
            Path dir = Path.of("build", "reports", "sim");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(name + ".txt"), text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        System.out.println("==== " + name + " ====\n" + text);
    }
}
