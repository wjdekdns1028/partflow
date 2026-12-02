package com.daun.partflow.integration.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Relay를 주기적으로 돌린다(실제 시간 기준, 기본 1초). fixedDelay라 앞 실행이 끝난 뒤에 다음이 시작되므로
 * 한 인스턴스 안에서는 실행이 겹치지 않는다. partflow.erp.relay.enabled=false면 띄우지 않는다.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "partflow.erp.relay.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final OutboxRelay relay;

    public OutboxRelayScheduler(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${partflow.erp.relay.fixed-delay-ms:1000}")
    public void tick() {
        try {
            relay.runOnce();
        } catch (Exception e) {
            // 한 번의 실패가 스케줄을 멈추지 않게 한다. 집힌 행은 잠금 만료 뒤 다시 대상이 된다.
            log.error("Outbox Relay 실행 실패", e);
        }
    }
}
