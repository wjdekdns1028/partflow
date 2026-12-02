package com.daun.mockerp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** 가상 ERP API (요구사항 7.4). 실제 MySQL 8에서 돈다. */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "spring.config.name=mock-erp")
class MockErpApiTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0").withDatabaseName("erp");

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM erp_document");
        faults(0.0, "ERROR_500", 0, 0);
    }

    // ---------- 전표 수신과 멱등 ----------

    @Test
    void 새_키면_저장하고_201을_준다() {
        ResponseEntity<Map> response = post("PURCHASE_ORDER-1", "PURCHASE_ORDER", "{\"poNo\":\"PO-261201-0001\",\"qty\":58}");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).containsEntry("idempotencyKey", "PURCHASE_ORDER-1");
        assertThat(count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT doc_type FROM erp_document", String.class)).isEqualTo("PURCHASE_ORDER");
        assertThat(jdbc.queryForObject("SELECT JSON_EXTRACT(payload, '$.qty') FROM erp_document", Integer.class)).isEqualTo(58);
    }

    @Test
    void 이미_받은_키면_409_DUPLICATE이고_다시_저장하지_않는다() {
        post("PURCHASE_ORDER-1", "PURCHASE_ORDER", "{\"qty\":58}");

        ResponseEntity<Map> again = post("PURCHASE_ORDER-1", "PURCHASE_ORDER", "{\"qty\":999}");

        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody()).containsEntry("code", "DUPLICATE");
        assertThat(count()).isEqualTo(1);
        // 처음 받은 내용이 그대로다.
        assertThat(jdbc.queryForObject("SELECT JSON_EXTRACT(payload, '$.qty') FROM erp_document", Integer.class)).isEqualTo(58);
    }

    @Test
    void 멱등키_헤더가_없으면_400이다() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> response = rest.postForEntity("/erp/api/documents",
                new HttpEntity<>("{\"type\":\"PURCHASE_ORDER\",\"payload\":{}}", headers), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).containsEntry("code", "MISSING_IDEMPOTENCY_KEY");
        assertThat(count()).isZero();
    }

    @Test
    void 본문에_type이나_payload가_없으면_400이다() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", "K-1");
        ResponseEntity<Map> response = rest.postForEntity("/erp/api/documents",
                new HttpEntity<>("{\"payload\":{}}", headers), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).containsEntry("code", "INVALID_DOCUMENT");
    }

    // ---------- 조회 ----------

    @Test
    void 받은_전표를_유형으로_걸러_조회하고_건수를_센다() {
        post("PURCHASE_ORDER-1", "PURCHASE_ORDER", "{\"poNo\":\"PO-1\"}");
        post("PURCHASE_ORDER-2", "PURCHASE_ORDER", "{\"poNo\":\"PO-2\"}");
        post("GOODS_RECEIPT-1", "GOODS_RECEIPT", "{\"grNo\":\"GR-1\"}");
        post("GOODS_RECEIPT-1", "GOODS_RECEIPT", "{\"grNo\":\"GR-1\"}");   // 중복

        Map all = rest.getForObject("/erp/api/documents", Map.class);
        assertThat(all.get("totalElements")).isEqualTo(3);
        Map receipts = rest.getForObject("/erp/api/documents?type=GOODS_RECEIPT", Map.class);
        assertThat(receipts.get("totalElements")).isEqualTo(1);
        assertThat(((List<Map<String, Object>>) receipts.get("content")).get(0))
                .containsEntry("idempotencyKey", "GOODS_RECEIPT-1").containsEntry("type", "GOODS_RECEIPT");

        assertThat(count()).isEqualTo(3);
        assertThat(rest.getForObject("/erp/api/documents/count?type=PURCHASE_ORDER", Map.class).get("count")).isEqualTo(2);
    }

    // ---------- 장애 주입 ----------

    @Test
    void ERROR_500_모드는_저장하지_않고_500을_준다() {
        faults(1.0, "ERROR_500", 0, 1);

        ResponseEntity<Map> response = post("PURCHASE_ORDER-1", "PURCHASE_ORDER", "{}");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(count()).isZero();
    }

    @Test
    void TIMEOUT_모드는_저장한_뒤_응답만_늦게_준다() {
        faults(1.0, "TIMEOUT", 400, 1);

        long started = System.nanoTime();
        ResponseEntity<Map> response = post("PURCHASE_ORDER-1", "PURCHASE_ORDER", "{}");
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        // 처리는 됐다(저장됨). 응답은 400ms 넘게 걸렸다: 보낸 쪽의 타임아웃이 이보다 짧으면 실패로 본다.
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(count()).isEqualTo(1);
        assertThat(elapsedMs).isGreaterThanOrEqualTo(400);

        // 보낸 쪽이 다시 보내면 이미 받은 전표라 409다(이번에도 늦게 응답한다).
        ResponseEntity<Map> retry = post("PURCHASE_ORDER-1", "PURCHASE_ORDER", "{}");
        assertThat(retry.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void 같은_시드면_같은_전표가_같은_시도에서_실패한다() {
        faults(0.5, "ERROR_500", 0, 7);
        List<Integer> first = sendTwiceEach(30);

        // 같은 설정을 다시 넣으면 시도 횟수가 초기화되어 처음부터 같은 판정이 나온다. 보내는 순서를 거꾸로 해도 같다.
        jdbc.update("DELETE FROM erp_document");
        faults(0.5, "ERROR_500", 0, 7);
        List<Integer> secondReversed = sendTwiceEachReversed(30);

        assertThat(secondReversed).isEqualTo(first);
        assertThat(first).contains(500).contains(201);   // 실패와 성공이 섞여 있다

        // 시드가 다르면 다른 전표가 실패한다.
        jdbc.update("DELETE FROM erp_document");
        faults(0.5, "ERROR_500", 0, 8);
        assertThat(sendTwiceEach(30)).isNotEqualTo(first);
    }

    @Test
    void 설정을_바꾸면_키별_시도_횟수가_초기화된다() {
        faults(0.5, "ERROR_500", 0, 7);
        int firstAttempt = post("K-A", "PURCHASE_ORDER", "{}").getStatusCode().value();
        post("K-A", "PURCHASE_ORDER", "{}");
        post("K-A", "PURCHASE_ORDER", "{}");

        jdbc.update("DELETE FROM erp_document");
        faults(0.5, "ERROR_500", 0, 7);

        // 초기화됐으므로 이번 요청은 다시 "1번째 시도"로 판정된다.
        assertThat(post("K-A", "PURCHASE_ORDER", "{}").getStatusCode().value()).isEqualTo(firstAttempt);
    }

    @Test
    void 장애_설정_값이_범위를_벗어나면_400이다() {
        assertThat(putFaults("{\"failRate\":1.5,\"mode\":\"ERROR_500\",\"latencyMs\":0,\"seed\":1}").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(putFaults("{\"failRate\":0.3,\"mode\":\"TIMEOUT\",\"latencyMs\":6000,\"seed\":1}").getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        // 실패한 설정은 반영되지 않는다.
        assertThat(rest.getForObject("/erp/admin/faults", Map.class)).containsEntry("failRate", 0.0);
    }

    // ---------- 도우미 ----------

    /** 키 n개를 순서대로, 키마다 두 번씩 보낸 응답 코드(키 0의 1·2번째, 키 1의 1·2번째 …). */
    private List<Integer> sendTwiceEach(int keys) {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < keys; i++) {
            statuses.add(post("DOC-" + i, "PURCHASE_ORDER", "{}").getStatusCode().value());
            statuses.add(post("DOC-" + i, "PURCHASE_ORDER", "{}").getStatusCode().value());
        }
        return statuses;
    }

    /** 같은 키들을 거꾸로 보내되, 결과는 sendTwiceEach와 같은 순서로 돌려준다. */
    private List<Integer> sendTwiceEachReversed(int keys) {
        Integer[] statuses = new Integer[keys * 2];
        for (int i = keys - 1; i >= 0; i--) {
            statuses[i * 2] = post("DOC-" + i, "PURCHASE_ORDER", "{}").getStatusCode().value();
            statuses[i * 2 + 1] = post("DOC-" + i, "PURCHASE_ORDER", "{}").getStatusCode().value();
        }
        return List.of(statuses);
    }

    private ResponseEntity<Map> post(String key, String type, String payloadJson) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", key);
        return rest.postForEntity("/erp/api/documents",
                new HttpEntity<>("{\"type\":\"%s\",\"payload\":%s}".formatted(type, payloadJson), headers), Map.class);
    }

    private void faults(double failRate, String mode, int latencyMs, long seed) {
        assertThat(putFaults("{\"failRate\":%s,\"mode\":\"%s\",\"latencyMs\":%d,\"seed\":%d}"
                .formatted(failRate, mode, latencyMs, seed)).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private ResponseEntity<Map> putFaults(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange("/erp/admin/faults", HttpMethod.PUT, new HttpEntity<>(json, headers), Map.class);
    }

    private long count() {
        return ((Number) rest.getForObject("/erp/api/documents/count", Map.class).get("count")).longValue();
    }
}
