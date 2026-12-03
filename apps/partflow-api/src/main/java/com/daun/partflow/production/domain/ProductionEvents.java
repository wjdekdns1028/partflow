package com.daun.partflow.production.domain;

import java.time.LocalDateTime;
import java.util.List;

/** 생산·라인의 앱 내부 이벤트. Outbox PRODUCTION_DONE(M5)과 WebSocket 방송(M6)은 여기에 붙인다. */
public final class ProductionEvents {

    private ProductionEvents() {
    }

    /** 부족한 부품 하나: 차 1대에 필요한 수량과 현재 쓸 수 있는 수량. */
    public record Missing(String itemCode, int required, int available) {
    }

    /** seq는 전체 생산 순번(1부터, VIN의 순번과 같다). */
    public record CarProduced(Long vehicleId, String vin, int seq, String specCode, String planNo, LocalDateTime producedAt,
            boolean recall) {
    }

    public record LineStopped(String reason, List<Missing> missing) {
    }

    public record LineResumed() {
    }
}
