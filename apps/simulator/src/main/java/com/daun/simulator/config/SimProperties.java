package com.daun.simulator.config;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** sim.* 설정. 기본값은 simulator.yml에 있고 요구사항 5장의 값과 같다. */
@ConfigurationProperties("sim")
public record SimProperties(long randomSeed, String speed, LocalDateTime startTime, LocalDateTime stopAt,
        boolean resetOnStart, boolean loopEnabled, List<String> allowedOrigins, Partflow partflow, Retry retry,
        Dealer dealer, Line line, Claim claim, Quality quality, Events events, Map<String, Supplier> suppliers) {

    public record Partflow(String baseUrl, int timeoutMs) {
    }

    /** 5xx·연결 실패 때 같은 요청을 다시 보내는 횟수와 간격. */
    public record Retry(int maxRetries, long intervalMs) {
    }

    public record Dealer(String stdSpec, int stdMin, int stdMax, String prmSpec, int prmMin, int prmMax) {
    }

    /** 가동 시간은 startHour 이상 endHour 미만이다. */
    public record Line(int startHour, int endHour, int taktMinutes, int retryMinutes) {
    }

    public record Claim(int minHours, int maxHours, double baseRate, double defectRate) {
    }

    public record Quality(int registerDelayHours) {
    }

    public record Events(int rollHour, double haltRate, int haltHours, double logisticsDelayRate,
            int logisticsDelayHours, double hiddenDefectRate) {
    }

    /** 협력사 성격(5.2). */
    public record Supplier(String name, int prepHours, double delayRate, int delayMinHours, int delayMaxHours,
            double rejectRate, int transitHours) {
    }
}
