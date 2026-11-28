package com.daun.partflow.clock.infra;

import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** POST /api/sim/clock 처리용. 1행짜리 business_clock을 잠그고 갱신한다. */
@Repository
public class ClockRepository {

    public record ClockState(LocalDateTime simTime, int speed, LocalDateTime lastClockAt) {
    }

    private final JdbcTemplate jdbc;
    private final Clock systemClock;

    public ClockRepository(JdbcTemplate jdbc, Clock systemClock) {
        this.jdbc = jdbc;
        this.systemClock = systemClock;
    }

    public ClockState lockForUpdate() {
        return jdbc.queryForObject(
                "SELECT sim_time, speed, last_clock_at FROM business_clock WHERE id = 1 FOR UPDATE",
                (rs, rowNum) -> new ClockState(rs.getObject("sim_time", LocalDateTime.class), rs.getInt("speed"),
                        rs.getObject("last_clock_at", LocalDateTime.class)));
    }

    public void tick(LocalDateTime simTime, int speed) {
        jdbc.update("UPDATE business_clock SET sim_time = ?, speed = ?, last_clock_at = ?, updated_at = ? WHERE id = 1",
                simTime, speed, simTime, LocalDateTime.now(systemClock));
    }
}
