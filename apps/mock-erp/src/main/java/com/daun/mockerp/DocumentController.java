package com.daun.mockerp;

import com.daun.mockerp.FaultInjector.Decision;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 전표 수신·조회 API (요구사항 7.4). */
@RestController
@RequestMapping("/erp/api/documents")
public class DocumentController {

    public static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final DocumentStore store;
    private final FaultInjector faultInjector;
    private final ObjectMapper objectMapper;

    public DocumentController(DocumentStore store, FaultInjector faultInjector, ObjectMapper objectMapper) {
        this.store = store;
        this.faultInjector = faultInjector;
        this.objectMapper = objectMapper;
    }

    /**
     * 전표 수신. Idempotency-Key 헤더가 필수다.
     * 새 키면 저장하고 201, 이미 받은 키면 409 DUPLICATE(다시 저장하지 않는다).
     */
    @PostMapping
    public ResponseEntity<Map<String, Object>> receive(
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @RequestBody(required = false) JsonNode body) throws Exception {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return error(HttpStatus.BAD_REQUEST, "MISSING_IDEMPOTENCY_KEY", "Idempotency-Key 헤더가 필요합니다");
        }
        if (body == null || !body.hasNonNull("type") || body.get("type").asText().isBlank() || !body.has("payload")) {
            return error(HttpStatus.BAD_REQUEST, "INVALID_DOCUMENT", "본문은 {type, payload} 형식이어야 합니다");
        }

        Decision fault = faultInjector.decide(idempotencyKey);
        if (fault.fail() && fault.mode() == FaultMode.ERROR_500) {
            // 저장하지 않고 실패한다.
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "INJECTED_ERROR", "주입된 장애(ERROR_500)");
        }

        boolean saved = store.saveIfAbsent(idempotencyKey, body.get("type").asText(),
                objectMapper.writeValueAsString(body.get("payload")));

        if (fault.fail() && fault.mode() == FaultMode.TIMEOUT) {
            // 처리는 끝났는데 응답만 늦게 간다. 보낸 쪽은 타임아웃으로 실패했다고 본다.
            Thread.sleep(fault.latencyMs());
        }

        if (!saved) {
            return error(HttpStatus.CONFLICT, "DUPLICATE", "이미 받은 전표입니다: " + idempotencyKey);
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("idempotencyKey", idempotencyKey);
        response.put("type", body.get("type").asText());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String type,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        int pageSize = Math.min(Math.max(size, 1), 200);
        int pageNo = Math.max(page, 0);
        List<Map<String, Object>> rows = store.find(blankToNull(type), pageNo, pageSize);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("content", rows.stream().map(this::toDocument).toList());
        response.put("page", pageNo);
        response.put("size", pageSize);
        response.put("totalElements", store.count(blankToNull(type)));
        return response;
    }

    /** 멱등키 기준 저장 건수(멱등성 검증용). */
    @GetMapping("/count")
    public Map<String, Object> count(@RequestParam(required = false) String type) {
        return Map.of("count", store.count(blankToNull(type)));
    }

    private Map<String, Object> toDocument(Map<String, Object> row) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("idempotencyKey", row.get("idempotency_key"));
        doc.put("type", row.get("doc_type"));
        try {
            doc.put("payload", objectMapper.readTree((String) row.get("payload")));
        } catch (Exception e) {
            doc.put("payload", row.get("payload"));
        }
        doc.put("receivedAt", String.valueOf(row.get("received_at")));
        return doc;
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String code, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
