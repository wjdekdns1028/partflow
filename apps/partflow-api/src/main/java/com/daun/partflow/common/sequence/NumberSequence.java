package com.daun.partflow.common.sequence;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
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
        // 행이 없으면 1로 만들고, 있으면 1 올린다. 이 문장이 행을 잠근다. 새 번호는 LAST_INSERT_ID(값)로 응답에 실어
        // 받아, 번호를 읽으러 DB를 한 번 더 다녀오지 않는다(차 생산은 재고 잠금을 쥔 채 번호를 뽑는다, 요구사항 8.2).
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO number_sequence (seq_key, last_no) VALUES (?, LAST_INSERT_ID(1))
                    ON DUPLICATE KEY UPDATE last_no = LAST_INSERT_ID(last_no + 1)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, key);
            return statement;
        }, keys);
        // 올린 경우 드라이버가 영향 행 수(2)만큼 키를 늘어놓으므로 첫 값만 쓴다.
        return ((Number) keys.getKeyList().get(0).values().iterator().next()).intValue();
    }
}
