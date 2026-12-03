package com.daun.partflow.world.infra;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** partflow.world.* 설정. allowedOrigins는 3D 월드가 뜨는 주소다(요구사항 6.1). */
@ConfigurationProperties("partflow.world")
public record WorldProperties(List<String> allowedOrigins) {
}
