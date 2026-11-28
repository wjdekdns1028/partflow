package com.daun.partflow.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 트랜잭션 롤백을 쓸 수 없는 테스트(시계, 배치)가 바꾼 데이터를 시드 상태로 되돌린다.
 * /api/admin/reset(M7)이 생기면 그쪽 로직을 쓰도록 바꾼다.
 */
@Component
public class DbReset {

    private final JdbcTemplate jdbc;

    public DbReset(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void toSeed() {
        jdbc.update("DELETE FROM purchase_order");
        jdbc.update("DELETE FROM mrp_result");
        jdbc.update("DELETE FROM mrp_run");
        jdbc.update("DELETE FROM production_plan");
        jdbc.update("DELETE FROM number_sequence");
        jdbc.update("""
                UPDATE business_clock
                SET sim_time = '2026-12-01 06:00:00', speed = 0, last_clock_at = '2026-12-01 06:00:00'
                WHERE id = 1
                """);
    }
}
