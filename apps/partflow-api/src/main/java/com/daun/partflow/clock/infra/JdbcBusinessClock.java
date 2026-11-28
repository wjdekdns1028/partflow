package com.daun.partflow.clock.infra;

import com.daun.partflow.clock.domain.BusinessClock;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** business_clock 테이블(항상 1행)에서 가상 시각을 읽는다. */
@Component
public class JdbcBusinessClock implements BusinessClock {

    private final JdbcTemplate jdbc;

    public JdbcBusinessClock(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public LocalDateTime now() {
        return jdbc.queryForObject("SELECT sim_time FROM business_clock WHERE id = 1", LocalDateTime.class);
    }
}
