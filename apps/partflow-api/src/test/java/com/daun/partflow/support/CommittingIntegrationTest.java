package com.daun.partflow.support;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 테스트 트랜잭션 없이 실제로 커밋하는 통합 테스트의 바탕.
 * 시계 갱신 뒤 트랜잭션 밖에서 MRP를 돌리는 흐름과 Spring Batch(트랜잭션 안에서 시작할 수 없음)를
 * 실제 그대로 확인하려고 쓴다. 테스트 앞뒤로 데이터를 시드 상태로 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, DbReset.class, EventCollector.class})
public abstract class CommittingIntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected DbReset dbReset;

    @Autowired
    protected EventCollector eventCollector;

    @BeforeEach
    void resetBefore() {
        dbReset.toSeed();
        eventCollector.clear();
    }

    @AfterEach
    void resetAfter() {
        dbReset.toSeed();
    }
}
