package com.daun.partflow.production.infra;

import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 1행짜리 line_status. 상태 변경은 조건부 UPDATE로 해서 "실제로 바뀌었는지"를 돌려준다. */
@Repository
public class LineStatusRepository {

    public record LineState(String status, String reason, LocalDateTime changedAt) {
    }

    private final JdbcTemplate jdbc;

    public LineStatusRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public LineState current() {
        return jdbc.queryForObject("SELECT status, reason, changed_at FROM line_status WHERE id = 1",
                (rs, rowNum) -> new LineState(rs.getString("status"), rs.getString("reason"),
                        rs.getObject("changed_at", LocalDateTime.class)));
    }

    /** RUNNING일 때만 STOPPED로 바꾼다. 동시에 여러 요청이 와도 한 요청만 true를 받는다. */
    public boolean stopIfRunning(String reason, LocalDateTime at) {
        return jdbc.update("""
                UPDATE line_status SET status = 'STOPPED', reason = ?, changed_at = ?
                WHERE id = 1 AND status = 'RUNNING'
                """, reason, at) == 1;
    }

    /** STOPPED일 때만 RUNNING으로 바꾼다. */
    public boolean resumeIfStopped(LocalDateTime at) {
        return jdbc.update("""
                UPDATE line_status SET status = 'RUNNING', reason = NULL, changed_at = ?
                WHERE id = 1 AND status = 'STOPPED'
                """, at) == 1;
    }
}
