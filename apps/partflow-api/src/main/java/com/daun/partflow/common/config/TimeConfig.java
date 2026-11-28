package com.daun.partflow.common.config;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * 실제 시각이 필요한 곳(감사 컬럼 created_at·updated_at)은 이 Clock 빈을 쓴다.
 * 업무 시각은 BusinessClock을 쓴다(요구사항 8.4).
 */
@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
public class TimeConfig {

    @Bean
    public Clock systemClock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    public DateTimeProvider auditingDateTimeProvider(Clock systemClock) {
        return () -> Optional.of(LocalDateTime.now(systemClock));
    }
}
