package com.daun.partflow.clock.infra;

import com.daun.partflow.clock.domain.BusinessClock;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** business_clock 테이블(항상 1행)에서 가상 시각을 읽고 쓴다. */
@Component
public class JdbcBusinessClock implements BusinessClock {

    private final JdbcTemplate jdbc;
    private final Clock systemClock;

    public JdbcBusinessClock(JdbcTemplate jdbc, Clock systemClock) {
        this.jdbc = jdbc;
        this.systemClock = systemClock;
    }

    @Override
    public LocalDateTime now() {
        return jdbc.queryForObject("SELECT sim_time FROM business_clock WHERE id = 1", LocalDateTime.class);
    }

    @Override
    public void advanceTo(LocalDateTime simTime) {
        // 조건을 UPDATE에 넣어, 동시에 들어온 요청이 시계를 되돌리지 못하게 한다.
        jdbc.update("UPDATE business_clock SET sim_time = ?, updated_at = ? WHERE id = 1 AND sim_time < ?",
                simTime, LocalDateTime.now(systemClock), simTime);
    }
}
