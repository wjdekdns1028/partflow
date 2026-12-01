package com.daun.partflow.integration.infra;

import com.daun.partflow.integration.application.ErpProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * 본사 ERP로 전표를 보낸다(FR-ERP-02). 타임아웃을 명시하고, 응답을 네 가지 결과로 분류한다.
 * 여기서는 보내고 분류만 한다. 재시도할지 포기할지는 받는 쪽(OutboxRecorder)이 정한다.
 */
@Component
public class ErpClient {

    public static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    private static final String DOCUMENTS_PATH = "/erp/api/documents";

    public enum Outcome {
        /** 2xx: ERP가 받았다. */
        SUCCESS,
        /** 409: ERP가 이미 받은 전표다. 받은 것이 확실하므로 성공으로 본다. */
        DUPLICATE,
        /** 5xx, 타임아웃, 연결 실패: 다시 보내면 될 수 있다. */
        RETRYABLE,
        /** 409 외의 4xx: 다시 보내도 같은 결과다. */
        REJECTED
    }

    /** httpStatus는 응답을 받지 못했으면(타임아웃, 연결 실패) null이다. */
    public record SendResult(Outcome outcome, Integer httpStatus, String error, int durationMs) {

        public boolean delivered() {
            return outcome == Outcome.SUCCESS || outcome == Outcome.DUPLICATE;
        }
    }

    private static final Logger log = LoggerFactory.getLogger(ErpClient.class);

    private final RestClient restClient;

    public ErpClient(ErpProperties properties) {
        Duration timeout = Duration.ofMillis(properties.timeoutMs());
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout).build());
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
    }

    /**
     * @param idempotencyKey ERP가 같은 전표를 한 번만 처리하게 하는 키
     * @param type           전표 유형
     * @param payloadJson    전표 내용(JSON 객체 문자열)
     */
    public SendResult send(String idempotencyKey, String type, String payloadJson) {
        String body = "{\"type\":\"" + type + "\",\"payload\":" + payloadJson + "}";
        long started = System.nanoTime();
        SendResult result;
        try {
            int status = restClient.post().uri(DOCUMENTS_PATH)
                    .header(IDEMPOTENCY_HEADER, idempotencyKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity()
                    .getStatusCode().value();
            result = new SendResult(Outcome.SUCCESS, status, null, elapsedMs(started));
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            Outcome outcome = status == 409 ? Outcome.DUPLICATE
                    : e.getStatusCode().is4xxClientError() ? Outcome.REJECTED : Outcome.RETRYABLE;
            String error = outcome == Outcome.DUPLICATE ? null : "HTTP " + status;
            result = new SendResult(outcome, status, error, elapsedMs(started));
        } catch (ResourceAccessException e) {
            // 타임아웃이나 연결 실패: ERP가 처리했는지 알 수 없다. 멱등키가 있으므로 다시 보내도 안전하다.
            result = new SendResult(Outcome.RETRYABLE, null, describe(e), elapsedMs(started));
        }
        // 외부 호출은 요청·응답 요약과 소요 시간을 남긴다(요구사항 8.3).
        log.info("ERP 전송 key={} type={} status={} outcome={} {}ms{}", idempotencyKey, type,
                result.httpStatus() == null ? "-" : result.httpStatus(), result.outcome(), result.durationMs(),
                result.error() == null ? "" : " error=" + result.error());
        return result;
    }

    private static int elapsedMs(long startedNanos) {
        return (int) ((System.nanoTime() - startedNanos) / 1_000_000);
    }

    private static String describe(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String name = root.getClass().getSimpleName();
        return root.getMessage() == null ? name : name + ": " + root.getMessage();
    }
}
