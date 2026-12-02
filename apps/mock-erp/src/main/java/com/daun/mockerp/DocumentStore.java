package com.daun.mockerp;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** erp_document 저장소. 멱등키의 UNIQUE 제약으로 같은 전표를 한 번만 저장한다. */
@Repository
public class DocumentStore {

    private final JdbcTemplate jdbc;
    private final Clock clock = Clock.systemDefaultZone();

    public DocumentStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return 새로 저장했으면 true, 이미 받은 키면 false */
    public boolean saveIfAbsent(String idempotencyKey, String docType, String payloadJson) {
        try {
            jdbc.update("INSERT INTO erp_document (idempotency_key, doc_type, payload, received_at) VALUES (?, ?, ?, ?)",
                    idempotencyKey, docType, payloadJson, LocalDateTime.now(clock));
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    public List<Map<String, Object>> find(String docType, int page, int size) {
        String where = docType == null ? "" : " WHERE doc_type = ?";
        String sql = "SELECT idempotency_key, doc_type, CAST(payload AS CHAR) AS payload, received_at FROM erp_document"
                + where + " ORDER BY id LIMIT ?, ?";
        return docType == null
                ? jdbc.queryForList(sql, page * size, size)
                : jdbc.queryForList(sql, docType, page * size, size);
    }

    /** 멱등키 기준 저장 건수(UNIQUE라 행 수와 같다). */
    public long count(String docType) {
        return docType == null
                ? jdbc.queryForObject("SELECT COUNT(*) FROM erp_document", Long.class)
                : jdbc.queryForObject("SELECT COUNT(*) FROM erp_document WHERE doc_type = ?", Long.class, docType);
    }
}
