package com.daun.simulator;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 시뮬레이터: 다운자동차 주변 세계(딜러, 협력사, 물류, 생산 라인, 정비소, 품질 담당자)를 흉내 내는 별도 앱.
 * 부품다있소 DB에 접근하지 않고 REST API만 부른다. 상태는 메모리에 둔다.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class SimulatorApplication {

    /** 설정 파일 이름(simulator.yml). */
    public static final String CONFIG_NAME = "simulator";

    public static void main(String[] args) {
        builder().run(args);
    }

    public static SpringApplicationBuilder builder() {
        return new SpringApplicationBuilder(SimulatorApplication.class)
                .properties("spring.config.name=" + CONFIG_NAME);
    }
}
