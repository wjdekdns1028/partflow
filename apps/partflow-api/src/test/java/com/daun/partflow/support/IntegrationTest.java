package com.daun.partflow.support;

import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * API 통합 테스트의 바탕. 실제 MySQL 8(Testcontainers)에 Flyway 시드(V2)까지 적용된 상태에서 돈다.
 * 테스트마다 트랜잭션을 롤백해 시드 상태로 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    /** 같은 트랜잭션 안에서 JDBC로 직접 확인하기 전에, JPA가 미뤄 둔 변경을 DB에 보낸다. */
    protected void flush() {
        entityManager.flush();
    }

    /**
     * JDBC로 직접 데이터를 고친 뒤 부른다. JPA가 기억하고 있는 엔티티를 비워, 다음 조회가 DB를 다시 읽게 한다.
     * (실제 요청은 요청마다 새로 읽으므로 테스트에서만 필요하다.)
     */
    protected void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
