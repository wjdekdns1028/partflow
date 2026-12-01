package com.daun.partflow.common.sequence;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 업무 번호의 일련번호를 뽑는다(요구사항 3.2). 예: PP-261201-001, PO-261201-0001.
 *
 * <p>number_sequence의 행을 잠그고 하나 올린다. 호출한 업무 트랜잭션 안에서 돌기 때문에
 * 같은 키를 쓰는 다른 트랜잭션은 커밋될 때까지 기다리고, 롤백되면 번호도 되돌아간다.
 */
@Component
public class NumberSequence {

    private static final DateTimeFormatter YYMMDD = DateTimeFormatter.ofPattern("yyMMdd");

    private final JdbcTemplate jdbc;

    public NumberSequence(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param prefix 번호 앞부분(예: "PP")
     * @param date   번호에 들어갈 날짜(가상 시각 기준)
     * @param digits 일련번호 자릿수
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String next(String prefix, LocalDate date, int digits) {
        String key = prefix + "-" + date.format(YYMMDD);
        return key + "-" + String.format("%0" + digits + "d", nextValue(key));
    }

    /** 날짜 없이 키 하나로 계속 이어지는 일련번호(예: VIN 순번). */
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextValue(String key) {
        // 행이 없으면 1로 만들고, 있으면 1 올린다. 이 문장이 행을 잠그므로 바로 읽은 값이 내 번호다.
        jdbc.update("""
                INSERT INTO number_sequence (seq_key, last_no) VALUES (?, 1)
                ON DUPLICATE KEY UPDATE last_no = last_no + 1
                """, key);
        return jdbc.queryForObject("SELECT last_no FROM number_sequence WHERE seq_key = ?", Integer.class, key);
    }
}
