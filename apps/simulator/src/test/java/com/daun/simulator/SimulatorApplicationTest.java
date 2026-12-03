package com.daun.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.daun.simulator.config.SimProperties;

/** 부품다있소 없이 뜬다(초기화는 하지 않는다). */
@SpringBootTest(properties = {"spring.config.name=simulator", "sim.reset-on-start=false", "sim.loop-enabled=false"})
class SimulatorApplicationTest {

    @Autowired
    SimProperties properties;

    @Test
    void 컨텍스트가_뜨고_협력사_성격_6곳을_읽는다() {
        assertThat(properties.suppliers()).hasSize(6);
        assertThat(properties.suppliers().get("SUP-04").delayRate()).isEqualTo(0.40);
        assertThat(properties.suppliers().get("SUP-04").prepHours()).isEqualTo(9);
        assertThat(properties.randomSeed()).isEqualTo(42);
        assertThat(properties.stopAt()).isNull();
    }
}
