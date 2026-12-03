package com.daun.simulator.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 제어 API의 CORS. 3D 월드(sim.allowed-origins)에만 연다. */
@Configuration
public class SimCorsConfig implements WebMvcConfigurer {

    private final SimProperties properties;

    public SimCorsConfig(SimProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/sim/**")
                .allowedOrigins(properties.allowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "PUT", "POST");
    }
}
