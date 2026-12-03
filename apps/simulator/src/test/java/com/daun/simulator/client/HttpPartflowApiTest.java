package com.daun.simulator.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.daun.simulator.client.PartflowDtos.Vehicle;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.support.TestProps;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sun.net.httpserver.HttpServer;

/** 5.6: 5xx·연결 실패는 재시도하고, 4xx는 재시도하지 않는다. 모든 호출에 X-Sim-Time을 붙인다(FR-SIM-02). */
class HttpPartflowApiTest {

    private static final LocalDateTime AT = LocalDateTime.parse("2026-12-01T10:15:00");

    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();
    private final List<String> simTimes = new ArrayList<>();
    /** 요청 순서대로 돌려줄 응답: {상태, 본문}. 마지막 것이 계속 쓰인다. */
    private final List<Object[]> responses = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            int index = Math.min(requests.getAndIncrement(), responses.size() - 1);
            simTimes.add(exchange.getRequestHeaders().getFirst("X-Sim-Time"));
            exchange.getRequestBody().readAllBytes();
            byte[] body = ((String) responses.get(index)[1]).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders((int) responses.get(index)[0], body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpPartflowApi api(String baseUrl) {
        SimProperties d = TestProps.defaults();
        SimProperties properties = new SimProperties(d.randomSeed(), d.speed(), d.startTime(), d.stopAt(),
                d.resetOnStart(), d.loopEnabled(), d.allowedOrigins(), new SimProperties.Partflow(baseUrl, 2000),
                new SimProperties.Retry(3, 1), d.dealer(), d.line(), d.claim(), d.quality(), d.events(), d.suppliers());
        return new HttpPartflowApi(properties, new ObjectMapper().registerModule(new JavaTimeModule()));
    }

    private HttpPartflowApi api() {
        return api("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private void respond(int status, String body) {
        responses.add(new Object[] {status, body});
    }

    @Test
    void 성공_응답을_읽고_X_Sim_Time을_붙인다() {
        respond(201, """
                {"vin":"DA1-000001","specCode":"DA1-STD","planNo":"PLN-1","producedAt":"2026-12-01T10:15:00",
                 "lots":[{"itemCode":"P-MTR","lotNo":"LOT-1","qty":4}],"모르는필드":1}""");

        ApiResult<Vehicle> result = api().produce(AT);

        assertThat(result.ok()).isTrue();
        assertThat(result.body().vin()).isEqualTo("DA1-000001");
        assertThat(result.body().lots()).hasSize(1);
        assertThat(simTimes).containsExactly("2026-12-01T10:15:00");
    }

    @Test
    void 서버_오류는_재시도해서_성공하면_그_결과를_돌려준다() {
        respond(500, "{}");
        respond(503, "{}");
        respond(201, "{\"vin\":\"DA1-000001\"}");

        ApiResult<Vehicle> result = api().produce(AT);

        assertThat(result.ok()).isTrue();
        assertThat(requests.get()).isEqualTo(3);
    }

    @Test
    void 재시도_3회까지_실패하면_예외를_던진다() {
        respond(500, "{}");

        assertThatThrownBy(() -> api().produce(AT)).isInstanceOf(PartflowUnavailableException.class);
        assertThat(requests.get()).isEqualTo(4);    // 첫 시도 + 재시도 3회
    }

    @Test
    void 연결_실패도_재시도_후_예외를_던진다() {
        int port = server.getAddress().getPort();
        server.stop(0);

        assertThatThrownBy(() -> api("http://127.0.0.1:" + port).produce(AT))
                .isInstanceOf(PartflowUnavailableException.class);
    }

    @Test
    void 클라이언트_오류는_재시도하지_않고_에러_코드를_돌려준다() {
        respond(409, "{\"code\":\"INSUFFICIENT_STOCK\",\"message\":\"재고 부족\",\"details\":{}}");

        ApiResult<Vehicle> result = api().produce(AT);

        assertThat(result.ok()).isFalse();
        assertThat(result.status()).isEqualTo(409);
        assertThat(result.hasError("INSUFFICIENT_STOCK")).isTrue();
        assertThat(requests.get()).isEqualTo(1);
    }

    @Test
    void 본문이_없는_성공_응답도_받는다() {
        respond(204, "");

        assertThat(api().reset().ok()).isTrue();
        assertThat(simTimes).containsExactly((String) null);     // 초기화에는 가상 시각이 없다
    }
}
