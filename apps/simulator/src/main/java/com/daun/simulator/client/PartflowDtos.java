package com.daun.simulator.client;

import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 부품다있소 API의 요청·응답 중 시뮬레이터가 쓰는 필드. 부품다있소의 클래스를 가져다 쓰지 않고 따로 정의한다
 * (실제 외부 시스템처럼 API 계약에만 의존한다, 요구사항 2.3). 모르는 필드는 무시한다.
 */
public final class PartflowDtos {

    private PartflowDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Mrp(String runNo, String status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ClockResult(LocalDateTime simTime, int speed, Mrp mrp) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LineStatus(String status, String reason, LocalDateTime changedAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Plan(String planNo, String specCode, int qty, LocalDateTime dueAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PurchaseOrder(String poNo, String supplierCode, String itemCode, int qty, int receivedQty,
            int shippableQty, String status, LocalDateTime needBy) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Delivery(String deliveryNo, String poNo, String supplierCode, String itemCode, int qty,
            LocalDateTime shippedAt, LocalDateTime eta, String status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GoodsReceipt(String grNo, String lotNo, int passQty, int failQty, String poNo, String poStatus) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UsedLot(String itemCode, String lotNo, int qty) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Vehicle(String vin, String specCode, String planNo, LocalDateTime producedAt, List<UsedLot> lots) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Suspect(String lotNo, String itemCode, String supplierCode, long claimCount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Page<T>(List<T> content, int page, int totalPages) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ErrorBody(String code, String message) {
    }
}
