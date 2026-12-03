package com.daun.simulator.support;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.Delivery;
import com.daun.simulator.client.PartflowDtos.GoodsReceipt;
import com.daun.simulator.client.PartflowDtos.PurchaseOrder;
import com.daun.simulator.client.PartflowDtos.Suspect;
import com.daun.simulator.client.PartflowDtos.UsedLot;
import com.daun.simulator.client.PartflowDtos.Vehicle;
import com.daun.simulator.client.PartflowUnavailableException;

/**
 * 발주의 상태 전이(SENT → ACKED → SHIPPED → RECEIVED·PARTIAL)와 생산 응답을 흉내 내는 가짜 부품다있소.
 * 에이전트의 일정이 맞는지 DB 없이 확인하는 데 쓴다.
 */
public class ScriptedPartflow extends FakePartflowApi {

    private static class Po {
        String poNo;
        String supplierCode;
        int qty;
        int received;
        String status = "SENT";
        boolean inTransit;
    }

    private final Map<String, Po> orders = new LinkedHashMap<>();
    private final Map<String, int[]> deliveries = new LinkedHashMap<>();
    /** 생산 응답 대본: "OK", "INSUFFICIENT_STOCK", "NO_OPEN_PLAN". 다 쓰면 fallback을 쓴다. */
    public final Deque<String> produceScript = new ArrayDeque<>();
    public String produceFallback = "NO_OPEN_PLAN";
    /** 생산된 차에 들어갔다고 응답할 LOT. */
    public List<UsedLot> lotsPerVehicle = List.of(new UsedLot("P-MTR", "LOT-MTR-1", 4));
    public final List<Suspect> suspectList = new ArrayList<>();
    private int vinSeq;
    private int lotSeq;

    public void addOrder(String supplierCode, String poNo, int qty) {
        Po po = new Po();
        po.poNo = poNo;
        po.supplierCode = supplierCode;
        po.qty = qty;
        orders.put(poNo, po);
    }

    public String statusOf(String poNo) {
        return orders.get(poNo).status;
    }

    private void checkUp() {
        if (down) {
            throw new PartflowUnavailableException("연결 실패(가짜)", null);
        }
    }

    @Override
    public ApiResult<List<PurchaseOrder>> supplierOrders(LocalDateTime at, String supplierCode, List<String> statuses) {
        checkUp();
        List<PurchaseOrder> found = orders.values().stream()
                .filter(po -> po.supplierCode.equals(supplierCode) && statuses.contains(po.status))
                .map(po -> new PurchaseOrder(po.poNo, po.supplierCode, "P-X", po.qty, po.received,
                        po.inTransit ? 0 : po.qty - po.received, po.status, null))
                .toList();
        return ApiResult.ok(200, found);
    }

    @Override
    public ApiResult<PurchaseOrder> ack(LocalDateTime at, String poNo) {
        checkUp();
        calls.add("ack " + at + " " + poNo);
        orders.get(poNo).status = "ACKED";
        return ApiResult.ok(200, null);
    }

    @Override
    public ApiResult<Delivery> ship(LocalDateTime at, String deliveryNo, String poNo, int qty, LocalDateTime shippedAt,
            LocalDateTime eta) {
        checkUp();
        calls.add("ship " + at + " " + deliveryNo + " " + poNo + " qty=" + qty + " eta=" + eta);
        Po po = orders.get(poNo);
        po.status = "SHIPPED";
        po.inTransit = true;
        deliveries.put(deliveryNo, new int[] {qty});
        return ApiResult.ok(201, null);
    }

    @Override
    public ApiResult<GoodsReceipt> receive(LocalDateTime at, String deliveryNo, int passQty, int failQty) {
        checkUp();
        calls.add("receive " + at + " " + deliveryNo + " pass=" + passQty + " fail=" + failQty);
        Po po = orders.values().stream().filter(o -> o.inTransit && calls.stream()
                .anyMatch(c -> c.startsWith("ship ") && c.contains(" " + deliveryNo + " " + o.poNo + " ")))
                .findFirst().orElseThrow();
        po.inTransit = false;
        po.received += passQty;
        po.status = po.received >= po.qty ? "RECEIVED" : "PARTIAL";
        String lotNo = passQty > 0 ? "LOT-" + (++lotSeq) : null;
        return ApiResult.ok(201, new GoodsReceipt("GR-" + deliveryNo, lotNo, passQty, failQty, po.poNo, po.status));
    }

    @Override
    public ApiResult<Vehicle> produce(LocalDateTime at) {
        checkUp();
        String outcome = produceScript.isEmpty() ? produceFallback : produceScript.poll();
        calls.add("produce " + at + " " + outcome);
        if (!"OK".equals(outcome)) {
            return ApiResult.failed(409, outcome, outcome);
        }
        String vin = "VIN-%04d".formatted(++vinSeq);
        return ApiResult.ok(201, new Vehicle(vin, "DA1-STD", "PLN-1", at, lotsPerVehicle));
    }

    @Override
    public ApiResult<List<Suspect>> suspects(LocalDateTime at) {
        checkUp();
        return ApiResult.ok(200, List.copyOf(suspectList));
    }
}
