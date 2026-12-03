package com.daun.partflow.world.infra;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 3D 월드(다른 출처, 기본 http://localhost:5173)가 브라우저에서 부르는 조회 API만 CORS로 연다(요구사항 6.1).
 * 쓰기 API와 그 밖의 조회는 열지 않는다.
 */
@Configuration
public class WorldCorsConfig implements WebMvcConfigurer {

    private final WorldProperties properties;

    public WorldCorsConfig(WorldProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = properties.allowedOrigins().toArray(String[]::new);
        registry.addMapping("/api/world/**").allowedOrigins(origins).allowedMethods("GET");
        registry.addMapping("/api/recalls").allowedOrigins(origins).allowedMethods("GET");
    }
}
