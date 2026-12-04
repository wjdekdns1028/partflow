package com.daun.partflow.mrp.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * partflow.mrp.* 설정.
 *
 * @param enabled      false면 시계 트리거 MRP를 하지 않는다(수동 실행은 된다)
 * @param autoRelease  true면 계산 뒤 발주를 만들어 SENT로 보낸다
 * @param horizonHours 기준 시각 + 이 시간 안에 납기가 오는 계획만 본다
 * @param chunkSize    네팅 단계에서 한 트랜잭션에 처리하는 품목 수(8.2에서 100·500·1000을 비교했다)
 */
@ConfigurationProperties("partflow.mrp")
public record MrpProperties(boolean enabled, boolean autoRelease, int horizonHours, int chunkSize) {

    public MrpProperties {
        if (chunkSize < 1) {
            throw new IllegalArgumentException("partflow.mrp.chunk-size는 1 이상이어야 합니다: " + chunkSize);
        }
    }
}
