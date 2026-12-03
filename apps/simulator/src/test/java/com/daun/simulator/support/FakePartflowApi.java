package com.daun.simulator.support;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowApi;
import com.daun.simulator.client.PartflowDtos.ClockResult;
import com.daun.simulator.client.PartflowDtos.Delivery;
import com.daun.simulator.client.PartflowDtos.GoodsReceipt;
import com.daun.simulator.client.PartflowDtos.LineStatus;
import com.daun.simulator.client.PartflowDtos.Plan;
import com.daun.simulator.client.PartflowDtos.PurchaseOrder;
import com.daun.simulator.client.PartflowDtos.Suspect;
import com.daun.simulator.client.PartflowDtos.Vehicle;
import com.daun.simulator.client.PartflowUnavailableException;

/** 호출을 기록만 하는 가짜 부품다있소. down을 켜면 재시도까지 실패한 것처럼 예외를 던진다. */
public class FakePartflowApi implements PartflowApi {

    /** 호출 기록. 예: "clock 2026-12-01T07:00 speed=1" */
    public final List<String> calls = new ArrayList<>();
    public boolean down;
    /** 품질 이슈 등록이 이 에러 코드로 실패한다(null이면 성공). */
    public String issueError;

    private <T> ApiResult<T> record(String call, T body) {
        if (down) {
            throw new PartflowUnavailableException("연결 실패(가짜): " + call, null);
        }
        calls.add(call);
        return ApiResult.ok(200, body);
    }

    @Override
    public ApiResult<ClockResult> clock(LocalDateTime at, int speed) {
        return record("clock " + at + " speed=" + speed, new ClockResult(at, speed, null));
    }

    @Override
    public ApiResult<Void> reset() {
        return record("reset", null);
    }

    @Override
    public ApiResult<LineStatus> lineStatus() {
        return record("lineStatus", new LineStatus("RUNNING", null, null));
    }

    @Override
    public ApiResult<Plan> createPlan(LocalDateTime at, String specCode, int qty, LocalDateTime dueAt) {
        return record("plan " + at + " " + specCode + " " + qty + " due=" + dueAt, new Plan("PLN", specCode, qty, dueAt));
    }

    @Override
    public ApiResult<List<PurchaseOrder>> supplierOrders(LocalDateTime at, String supplierCode, List<String> statuses) {
        return record("orders " + at + " " + supplierCode, List.of());
    }

    @Override
    public ApiResult<PurchaseOrder> ack(LocalDateTime at, String poNo) {
        return record("ack " + at + " " + poNo, null);
    }

    @Override
    public ApiResult<Delivery> ship(LocalDateTime at, String deliveryNo, String poNo, int qty, LocalDateTime shippedAt,
            LocalDateTime eta) {
        return record("ship " + at + " " + deliveryNo, null);
    }

    @Override
    public ApiResult<Delivery> delay(LocalDateTime at, String deliveryNo, LocalDateTime newEta) {
        return record("delay " + at + " " + deliveryNo + " eta=" + newEta, null);
    }

    @Override
    public ApiResult<GoodsReceipt> receive(LocalDateTime at, String deliveryNo, int passQty, int failQty) {
        return record("receive " + at + " " + deliveryNo, null);
    }

    @Override
    public ApiResult<Vehicle> produce(LocalDateTime at) {
        if (down) {
            throw new PartflowUnavailableException("연결 실패(가짜)", null);
        }
        calls.add("produce " + at);
        return ApiResult.failed(409, "NO_OPEN_PLAN", "열린 계획이 없습니다");
    }

    @Override
    public ApiResult<Void> claim(LocalDateTime at, String vin, String itemCode, String symptom, String lotNo) {
        return record("claim " + at + " " + vin + " " + itemCode + " lot=" + lotNo, null);
    }

    @Override
    public ApiResult<List<Suspect>> suspects(LocalDateTime at) {
        return record("suspects " + at, List.of());
    }

    @Override
    public ApiResult<Void> registerIssue(LocalDateTime at, String lotNo, String source, String description) {
        if (issueError != null && !down) {
            calls.add("issue " + at + " " + lotNo + " " + source + " → " + issueError);
            return ApiResult.failed("ISSUE_ALREADY_OPEN".equals(issueError) ? 409 : 404, issueError, issueError);
        }
        return record("issue " + at + " " + lotNo + " " + source, null);
    }

    @Override
    public ApiResult<Void> notice(LocalDateTime at, String supplierCode, String type, LocalDateTime fromAt,
            LocalDateTime toAt, String message) {
        return record("notice " + at + " " + supplierCode + " " + type, null);
    }
}
