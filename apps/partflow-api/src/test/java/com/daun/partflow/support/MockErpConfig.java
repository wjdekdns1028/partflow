package com.daun.partflow.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.MySQLContainer;

/** 연계 테스트용: 가상 ERP를 띄우고, 부품다있소가 그 주소로 전표를 보내게 한다. */
@TestConfiguration(proxyBeanMethods = false)
public class MockErpConfig {

    @Bean(destroyMethod = "close")
    MockErpServer mockErpServer(MySQLContainer<?> mysql) {
        return new MockErpServer(mysql);
    }

    @Bean
    DynamicPropertyRegistrar erpBaseUrl(MockErpServer mockErpServer) {
        return registry -> registry.add("partflow.erp.base-url", mockErpServer::baseUrl);
    }
}
