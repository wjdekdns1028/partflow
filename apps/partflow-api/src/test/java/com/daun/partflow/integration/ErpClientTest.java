package com.daun.partflow.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.daun.partflow.integration.application.ErpProperties;
import com.daun.partflow.integration.infra.ErpClient;
import com.daun.partflow.integration.infra.ErpClient.Outcome;
import com.daun.partflow.integration.infra.ErpClient.SendResult;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * FR-ERP-02·03의 응답 분류. ERP 자리에 원하는 응답을 주는 작은 HTTP 서버를 둔다
 * (가상 ERP는 400 같은 응답을 일부러 내게 할 수 없어서, 분류 규칙만 따로 확인한다).
 */
class ErpClientTest {

    HttpServer server;
    ErpClient client;
    volatile int responseStatus = 201;
    volatile long responseDelayMs = 0;
    final AtomicReference<String> receivedKey = new AtomicReference<>();
    final AtomicReference<String> receivedBody = new AtomicReference<>();

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/erp/api/documents", exchange -> {
            receivedKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(responseDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        server.start();
        client = clientFor("http://localhost:" + server.getAddress().getPort(), 300);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void 멱등키_헤더와_type_payload_본문을_보낸다() {
        SendResult result = client.send("PURCHASE_ORDER-7", "PURCHASE_ORDER", "{\"poNo\":\"PO-261201-0007\",\"qty\":58}");

        assertThat(result.outcome()).isEqualTo(Outcome.SUCCESS);
        assertThat(result.httpStatus()).isEqualTo(201);
        assertThat(result.error()).isNull();
        assertThat(receivedKey.get()).isEqualTo("PURCHASE_ORDER-7");
        assertThat(receivedBody.get())
                .isEqualTo("{\"type\":\"PURCHASE_ORDER\",\"payload\":{\"poNo\":\"PO-261201-0007\",\"qty\":58}}");
    }

    @ParameterizedTest(name = "HTTP {0} → {1}")
    @CsvSource({
            "200, SUCCESS", "201, SUCCESS",
            "409, DUPLICATE",                        // 이미 받은 전표: 성공으로 본다
            "400, REJECTED", "404, REJECTED", "422, REJECTED",   // 다시 보내도 같은 결과
            "500, RETRYABLE", "502, RETRYABLE", "503, RETRYABLE"})
    void 응답_코드를_결과로_분류한다(int status, Outcome expected) {
        responseStatus = status;

        SendResult result = client.send("K-1", "PURCHASE_ORDER", "{}");

        assertThat(result.outcome()).isEqualTo(expected);
        assertThat(result.httpStatus()).isEqualTo(status);
        assertThat(result.delivered()).isEqualTo(expected == Outcome.SUCCESS || expected == Outcome.DUPLICATE);
    }

    @Test
    void 응답이_타임아웃보다_늦으면_재시도_대상이고_상태_코드는_없다() {
        responseDelayMs = 1000;   // 타임아웃 300ms

        SendResult result = client.send("K-1", "PURCHASE_ORDER", "{}");

        assertThat(result.outcome()).isEqualTo(Outcome.RETRYABLE);
        assertThat(result.httpStatus()).isNull();
        assertThat(result.error()).isNotBlank();
        assertThat(result.durationMs()).isBetween(250, 900);   // 타임아웃에서 끊었다
        // 서버는 요청을 받았다: "처리는 됐는데 응답을 못 받은" 상황
        assertThat(receivedKey.get()).isEqualTo("K-1");
    }

    @Test
    void 연결할_수_없으면_재시도_대상이다() {
        int closedPort = server.getAddress().getPort();
        server.stop(0);

        SendResult result = clientFor("http://localhost:" + closedPort, 300).send("K-1", "PURCHASE_ORDER", "{}");

        assertThat(result.outcome()).isEqualTo(Outcome.RETRYABLE);
        assertThat(result.httpStatus()).isNull();
        assertThat(result.error()).isNotBlank();
    }

    private static ErpClient clientFor(String baseUrl, int timeoutMs) {
        return new ErpClient(new ErpProperties(baseUrl, timeoutMs,
                new ErpProperties.Relay(false, 1000, 20, 10, 30), new ErpProperties.Retry(5, 1000, 60_000)));
    }
}
