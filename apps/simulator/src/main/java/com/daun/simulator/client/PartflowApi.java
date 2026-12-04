package com.daun.simulator.client;

import java.time.LocalDateTime;
import java.util.List;

import com.daun.simulator.client.PartflowDtos.ClockResult;
import com.daun.simulator.client.PartflowDtos.Delivery;
import com.daun.simulator.client.PartflowDtos.GoodsReceipt;
import com.daun.simulator.client.PartflowDtos.LineStatus;
import com.daun.simulator.client.PartflowDtos.Plan;
import com.daun.simulator.client.PartflowDtos.PurchaseOrder;
import com.daun.simulator.client.PartflowDtos.BomNode;
import com.daun.simulator.client.PartflowDtos.Kpi;
import com.daun.simulator.client.PartflowDtos.Stock;
import com.daun.simulator.client.PartflowDtos.Suspect;
import com.daun.simulator.client.PartflowDtos.TraceRange;
import com.daun.simulator.client.PartflowDtos.Usage;
import com.daun.simulator.client.PartflowDtos.Vehicle;

/**
 * 시뮬레이터가 부르는 부품다있소 API. at은 그 작업의 가상 시각이고 X-Sim-Time 헤더로 나간다(FR-SIM-02).
 * 5xx·연결 실패는 재시도하고, 그래도 안 되면 PartflowUnavailableException을 던진다. 4xx는 결과로 돌려준다.
 */
public interface PartflowApi {

    /** POST /api/sim/clock. 정각마다, 그리고 배속이 바뀔 때. */
    ApiResult<ClockResult> clock(LocalDateTime at, int speed);

    /** POST /api/admin/reset (local 프로필만). */
    ApiResult<Void> reset();

    /** GET /api/line-status. 조회라서 X-Sim-Time을 붙이지 않는다. */
    ApiResult<LineStatus> lineStatus();

    /** POST /api/production-plans (딜러). */
    ApiResult<Plan> createPlan(LocalDateTime at, String specCode, int qty, LocalDateTime dueAt);

    /** GET /api/suppliers/{code}/purchase-orders?status= (협력사). 모든 페이지를 읽는다. */
    ApiResult<List<PurchaseOrder>> supplierOrders(LocalDateTime at, String supplierCode, List<String> statuses);

    /** POST /api/purchase-orders/{poNo}/ack (협력사). */
    ApiResult<PurchaseOrder> ack(LocalDateTime at, String poNo);

    /** POST /api/deliveries (협력사 출하). deliveryNo가 멱등키다. */
    ApiResult<Delivery> ship(LocalDateTime at, String deliveryNo, String poNo, int qty, LocalDateTime shippedAt,
            LocalDateTime eta);

    /** POST /api/deliveries/{deliveryNo}/delay (물류 지연). */
    ApiResult<Delivery> delay(LocalDateTime at, String deliveryNo, LocalDateTime newEta);

    /** POST /api/goods-receipts (물류·검사). deliveryNo가 멱등키다. */
    ApiResult<GoodsReceipt> receive(LocalDateTime at, String deliveryNo, int passQty, int failQty);

    /** POST /api/vehicles, specCode 없이(생산 라인). */
    ApiResult<Vehicle> produce(LocalDateTime at);

    /** POST /api/service-claims (정비소). lotNo는 없을 수 있다. */
    ApiResult<Void> claim(LocalDateTime at, String vin, String itemCode, String symptom, String lotNo);

    /** GET /api/quality/suspects (품질 담당자). */
    ApiResult<List<Suspect>> suspects(LocalDateTime at);

    /** POST /api/quality-issues (품질 담당자, 협력사 불량 통보). */
    ApiResult<Void> registerIssue(LocalDateTime at, String lotNo, String source, String description);

    /** GET /api/inventory. 품목별 현재고(평균 재고 금액 계산용). 조회라서 X-Sim-Time을 붙이지 않는다. */
    ApiResult<List<Stock>> inventory();

    /** POST /api/sim/kpi (FR-KPI-12). */
    ApiResult<Void> kpi(LocalDateTime at, Kpi kpi);

    /** GET /api/recalls의 대상 차량 수(LOT 추적으로 찾은 리콜 범위). */
    ApiResult<Long> recallCount();

    /** GET /api/trace/items/{itemCode}/vehicles (FR-KPI-02). LOT 기록이 없다고 가정한 리콜 범위를 구할 때 쓴다. */
    ApiResult<TraceRange> vehiclesByItem(String itemCode, LocalDateTime from, LocalDateTime to);

    /** GET /api/inventory/usage (FR-KPI-01). from 이상 to 미만의 품목별 출고 합계. */
    ApiResult<List<Usage>> usage(LocalDateTime from, LocalDateTime to);

    /** GET /api/boms/{itemCode}/explode?spec= (대당 소요량). */
    ApiResult<BomNode> explode(String itemCode, String specCode);

    /** POST /api/purchase-orders (수동 발주, FR-PO-03). CREATED로 만들어진다. */
    ApiResult<PurchaseOrder> createOrder(LocalDateTime at, String itemCode, int qty, LocalDateTime needBy,
            boolean urgent);

    /** POST /api/purchase-orders/{poNo}/send (FR-PO-04). */
    ApiResult<PurchaseOrder> sendOrder(LocalDateTime at, String poNo);

    /** POST /api/suppliers/{code}/notices (공급 중단·재개). */
    ApiResult<Void> notice(LocalDateTime at, String supplierCode, String type, LocalDateTime fromAt,
            LocalDateTime toAt, String message);
}
