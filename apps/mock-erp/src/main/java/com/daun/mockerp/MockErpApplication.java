package com.daun.mockerp;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** 가상 ERP: 본사 ERP를 흉내 내는 별도 앱. 전표를 받아 저장하고, 장애를 일부러 일으킬 수 있다. */
@SpringBootApplication
public class MockErpApplication {

    /** 설정 파일 이름(mock-erp.yml). */
    public static final String CONFIG_NAME = "mock-erp";

    public static void main(String[] args) {
        builder().run(args);
    }

    public static SpringApplicationBuilder builder() {
        return new SpringApplicationBuilder(MockErpApplication.class)
                .properties("spring.config.name=" + CONFIG_NAME);
    }
}
