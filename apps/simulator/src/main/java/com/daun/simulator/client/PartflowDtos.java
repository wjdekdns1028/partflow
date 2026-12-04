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
            int shippableQty, String status, LocalDateTime needBy, boolean urgent, boolean late) {

        public PurchaseOrder(String poNo, String supplierCode, String itemCode, int qty, int receivedQty,
                int shippableQty, String status, LocalDateTime needBy) {
            this(poNo, supplierCode, itemCode, qty, receivedQty, shippableQty, status, needBy, false, false);
        }
    }

    /** GET /api/inventory의 한 행. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Stock(String itemCode, int onHandQty) {
    }

    /** GET /api/inventory/usage의 한 행. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(String itemCode, long qty) {
    }

    /** GET /api/trace/items/{itemCode}/vehicles. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TraceRange(String itemCode, long count, List<String> vins) {
    }

    /** GET /api/boms/{itemCode}/explode의 노드. totalQty는 루트 1개 기준 누적 수량이다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BomNode(String itemCode, long totalQty, List<BomNode> children) {
    }

    /** POST /api/sim/kpi의 본문(FR-KPI-12). */
    public record Kpi(String mode, long seed, long revenue, double lineStopHours, long avgInventoryValue,
            int recallCount, long profit) {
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
    public record Page<T>(List<T> content, int page, int totalPages, long totalElements) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ErrorBody(String code, String message, java.util.Map<String, Object> details) {
    }
}
