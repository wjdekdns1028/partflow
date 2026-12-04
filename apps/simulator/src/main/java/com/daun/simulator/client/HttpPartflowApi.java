package com.daun.simulator.client;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.daun.simulator.client.PartflowDtos.ClockResult;
import com.daun.simulator.client.PartflowDtos.Delivery;
import com.daun.simulator.client.PartflowDtos.ErrorBody;
import com.daun.simulator.client.PartflowDtos.GoodsReceipt;
import com.daun.simulator.client.PartflowDtos.LineStatus;
import com.daun.simulator.client.PartflowDtos.Page;
import com.daun.simulator.client.PartflowDtos.Plan;
import com.daun.simulator.client.PartflowDtos.PurchaseOrder;
import com.daun.simulator.client.PartflowDtos.BomNode;
import com.daun.simulator.client.PartflowDtos.Kpi;
import com.daun.simulator.client.PartflowDtos.Stock;
import com.daun.simulator.client.PartflowDtos.Suspect;
import com.daun.simulator.client.PartflowDtos.TraceRange;
import com.daun.simulator.client.PartflowDtos.Usage;
import com.daun.simulator.client.PartflowDtos.Vehicle;
import com.daun.simulator.config.SimProperties;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 부품다있소 REST API 호출. 5xx와 연결 실패는 sim.retry.*만큼 다시 보내고(5.6), 그래도 안 되면
 * PartflowUnavailableException을 던진다. 4xx는 다시 보내지 않고 결과로 돌려준다.
 */
@Component
public class HttpPartflowApi implements PartflowApi {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(HttpPartflowApi.class);
    static final String SIM_TIME_HEADER = "X-Sim-Time";
    private static final int PAGE_SIZE = 200;

    private final RestClient client;
    private final ObjectMapper objectMapper;
    private final int maxRetries;
    private final long retryIntervalMs;

    public HttpPartflowApi(SimProperties properties, ObjectMapper objectMapper) {
        Duration timeout = Duration.ofMillis(properties.partflow().timeoutMs());
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout)
                .build());
        factory.setReadTimeout(timeout);
        this.client = RestClient.builder().baseUrl(properties.partflow().baseUrl()).requestFactory(factory).build();
        this.objectMapper = objectMapper;
        this.maxRetries = properties.retry().maxRetries();
        this.retryIntervalMs = properties.retry().intervalMs();
    }

    @Override
    public ApiResult<ClockResult> clock(LocalDateTime at, int speed) {
        return call(HttpMethod.POST, "/api/sim/clock", at, body("simTime", at, "speed", speed), type(ClockResult.class));
    }

    @Override
    public ApiResult<Void> reset() {
        return call(HttpMethod.POST, "/api/admin/reset", null, null, null);
    }

    @Override
    public ApiResult<LineStatus> lineStatus() {
        return call(HttpMethod.GET, "/api/line-status", null, null, type(LineStatus.class));
    }

    @Override
    public ApiResult<Plan> createPlan(LocalDateTime at, String specCode, int qty, LocalDateTime dueAt) {
        return call(HttpMethod.POST, "/api/production-plans", at, body("specCode", specCode, "qty", qty, "dueAt", dueAt),
                type(Plan.class));
    }

    @Override
    public ApiResult<List<PurchaseOrder>> supplierOrders(LocalDateTime at, String supplierCode, List<String> statuses) {
        JavaType pageType = objectMapper.getTypeFactory().constructParametricType(Page.class, PurchaseOrder.class);
        StringBuilder query = new StringBuilder();
        statuses.forEach(status -> query.append("status=").append(status).append('&'));
        List<PurchaseOrder> all = new ArrayList<>();
        for (int page = 0;; page++) {
            ApiResult<Page<PurchaseOrder>> result = call(HttpMethod.GET, "/api/suppliers/" + supplierCode
                    + "/purchase-orders?" + query + "page=" + page + "&size=" + PAGE_SIZE, at, null, pageType);
            if (!result.ok()) {
                return ApiResult.failed(result.status(), result.errorCode(), result.errorMessage());
            }
            all.addAll(result.body().content());
            if (page + 1 >= result.body().totalPages()) {
                return ApiResult.ok(result.status(), all);
            }
        }
    }

    @Override
    public ApiResult<PurchaseOrder> ack(LocalDateTime at, String poNo) {
        return call(HttpMethod.POST, "/api/purchase-orders/" + poNo + "/ack", at, null, type(PurchaseOrder.class));
    }

    @Override
    public ApiResult<Delivery> ship(LocalDateTime at, String deliveryNo, String poNo, int qty, LocalDateTime shippedAt,
            LocalDateTime eta) {
        return call(HttpMethod.POST, "/api/deliveries", at,
                body("deliveryNo", deliveryNo, "poNo", poNo, "qty", qty, "shippedAt", shippedAt, "eta", eta),
                type(Delivery.class));
    }

    @Override
    public ApiResult<Delivery> delay(LocalDateTime at, String deliveryNo, LocalDateTime newEta) {
        return call(HttpMethod.POST, "/api/deliveries/" + deliveryNo + "/delay", at, body("newEta", newEta),
                type(Delivery.class));
    }

    @Override
    public ApiResult<GoodsReceipt> receive(LocalDateTime at, String deliveryNo, int passQty, int failQty) {
        return call(HttpMethod.POST, "/api/goods-receipts", at,
                body("deliveryNo", deliveryNo, "passQty", passQty, "failQty", failQty), type(GoodsReceipt.class));
    }

    @Override
    public ApiResult<Vehicle> produce(LocalDateTime at) {
        return call(HttpMethod.POST, "/api/vehicles", at, null, type(Vehicle.class));
    }

    @Override
    public ApiResult<Void> claim(LocalDateTime at, String vin, String itemCode, String symptom, String lotNo) {
        return call(HttpMethod.POST, "/api/service-claims", at,
                body("vin", vin, "itemCode", itemCode, "symptom", symptom, "lotNo", lotNo), null);
    }

    @Override
    public ApiResult<List<Suspect>> suspects(LocalDateTime at) {
        return call(HttpMethod.GET, "/api/quality/suspects", at, null,
                objectMapper.getTypeFactory().constructCollectionType(List.class, Suspect.class));
    }

    @Override
    public ApiResult<Void> registerIssue(LocalDateTime at, String lotNo, String source, String description) {
        return call(HttpMethod.POST, "/api/quality-issues", at,
                body("lotNo", lotNo, "source", source, "description", description), null);
    }

    @Override
    public ApiResult<Void> notice(LocalDateTime at, String supplierCode, String type, LocalDateTime fromAt,
            LocalDateTime toAt, String message) {
        return call(HttpMethod.POST, "/api/suppliers/" + supplierCode + "/notices", at,
                body("type", type, "fromAt", fromAt, "toAt", toAt, "message", message), null);
    }

    @Override
    public ApiResult<List<Stock>> inventory() {
        JavaType pageType = objectMapper.getTypeFactory().constructParametricType(Page.class, Stock.class);
        ApiResult<Page<Stock>> result = call(HttpMethod.GET, "/api/inventory?page=0&size=" + PAGE_SIZE, null, null,
                pageType);
        return result.ok() ? ApiResult.ok(result.status(), result.body().content())
                : ApiResult.failed(result.status(), result.errorCode(), result.errorMessage());
    }

    @Override
    public ApiResult<Void> kpi(LocalDateTime at, Kpi kpi) {
        return call(HttpMethod.POST, "/api/sim/kpi", at, kpi, null);
    }

    @Override
    public ApiResult<Long> recallCount() {
        JavaType pageType = objectMapper.getTypeFactory().constructParametricType(Page.class, Object.class);
        ApiResult<Page<Object>> result = call(HttpMethod.GET, "/api/recalls?page=0&size=1", null, null, pageType);
        return result.ok() ? ApiResult.ok(result.status(), result.body().totalElements())
                : ApiResult.failed(result.status(), result.errorCode(), result.errorMessage());
    }

    @Override
    public ApiResult<TraceRange> vehiclesByItem(String itemCode, LocalDateTime from, LocalDateTime to) {
        return call(HttpMethod.GET, "/api/trace/items/" + itemCode + "/vehicles?from=" + iso(from) + "&to=" + iso(to),
                null, null, type(TraceRange.class));
    }

    @Override
    public ApiResult<List<Usage>> usage(LocalDateTime from, LocalDateTime to) {
        return call(HttpMethod.GET, "/api/inventory/usage?from=" + iso(from) + "&to=" + iso(to), null, null,
                objectMapper.getTypeFactory().constructCollectionType(List.class, Usage.class));
    }

    @Override
    public ApiResult<BomNode> explode(String itemCode, String specCode) {
        return call(HttpMethod.GET, "/api/boms/" + itemCode + "/explode?spec=" + specCode, null, null,
                type(BomNode.class));
    }

    @Override
    public ApiResult<PurchaseOrder> createOrder(LocalDateTime at, String itemCode, int qty, LocalDateTime needBy,
            boolean urgent) {
        return call(HttpMethod.POST, "/api/purchase-orders", at,
                body("itemCode", itemCode, "qty", qty, "needBy", needBy, "urgent", urgent), type(PurchaseOrder.class));
    }

    @Override
    public ApiResult<PurchaseOrder> sendOrder(LocalDateTime at, String poNo) {
        return call(HttpMethod.POST, "/api/purchase-orders/" + poNo + "/send", at, null, type(PurchaseOrder.class));
    }

    private static String iso(LocalDateTime time) {
        return time.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    private JavaType type(Class<?> type) {
        return objectMapper.constructType(type);
    }

    /** null 값은 뺀 요청 본문. */
    private static Map<String, Object> body(Object... keyValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            if (keyValues[i + 1] != null) {
                body.put((String) keyValues[i], keyValues[i + 1]);
            }
        }
        return body;
    }

    /** 5xx 응답. 재시도 대상이다. */
    private static class ServerErrorException extends RuntimeException {
        ServerErrorException(String message) {
            super(message);
        }
    }

    private <T> ApiResult<T> call(HttpMethod method, String uri, LocalDateTime at, Object body, JavaType type) {
        RuntimeException last = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            if (attempt > 0) {
                sleepBeforeRetry();
            }
            try {
                return callOnce(method, uri, at, body, type);
            } catch (ServerErrorException | ResourceAccessException e) {
                last = e;
            }
        }
        throw new PartflowUnavailableException("%s %s: %s (재시도 %d회 후)".formatted(method, uri,
                last == null ? "" : last.getMessage(), maxRetries), last);
    }

    private <T> ApiResult<T> callOnce(HttpMethod method, String uri, LocalDateTime at, Object body, JavaType type) {
        RestClient.RequestBodySpec request = client.method(method).uri(uri);
        if (at != null) {
            request.header(SIM_TIME_HEADER, at.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        long started = System.nanoTime();
        return request.exchange((req, res) -> {
            int status = res.getStatusCode().value();
            byte[] bytes = res.getBody().readAllBytes();
            // 외부 호출은 요청·응답 요약과 소요 시간을 남긴다(8.3). 한 스텝에 수십 건이라 성공은 DEBUG로 둔다.
            long ms = (System.nanoTime() - started) / 1_000_000;
            if (status >= 500) {
                log.warn("부품다있소 {} {} simTime={} status={} {}ms", method, uri, at, status, ms);
            } else {
                log.debug("부품다있소 {} {} simTime={} status={} {}ms", method, uri, at, status, ms);
            }
            if (status >= 500) {
                throw new ServerErrorException("HTTP " + status);
            }
            if (status >= 400) {
                ErrorBody error = parseError(bytes);
                return ApiResult.<T>failed(status, error.code(), error.message(), error.details());
            }
            T parsed = type == null || bytes.length == 0 ? null : objectMapper.readValue(bytes, type);
            return ApiResult.ok(status, parsed);
        });
    }

    private ErrorBody parseError(byte[] bytes) {
        try {
            return objectMapper.readValue(bytes, ErrorBody.class);
        } catch (IOException e) {
            return new ErrorBody(null, new String(bytes, java.nio.charset.StandardCharsets.UTF_8), null);
        }
    }

    private void sleepBeforeRetry() {
        try {
            Thread.sleep(retryIntervalMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PartflowUnavailableException("재시도 대기 중 중단됨", e);
        }
    }
}
