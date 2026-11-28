package com.daun.partflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * M0 완료 기준: 실제 MySQL 8에서 Flyway 마이그레이션이 성공하고 앱이 UP으로 뜬다.
 */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class SchemaMigrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TestRestTemplate rest;

    @Test
    void 마이그레이션_후_업무_테이블_25개가_있다() {
        List<String> tables = jdbc.queryForList(
                """
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name NOT LIKE 'BATCH\\_%'
                ORDER BY table_name
                """,
                String.class);

        assertThat(tables).containsExactly(
                "bom", "business_clock", "delivery", "goods_receipt", "interface_log",
                "interface_outbox", "inventory", "inventory_tx", "item", "item_supplier",
                "line_status", "lot", "lot_consumption", "mrp_result", "mrp_run", "number_sequence",
                "production_plan", "purchase_order", "quality_issue", "service_claim",
                "spec", "spec_option", "supplier", "supplier_notice", "vehicle");
    }

    @Test
    void 결정_사항으로_추가한_컬럼이_있다() {
        assertThat(columnsOf("purchase_order")).contains("urgent", "late");
        assertThat(columnsOf("quality_issue")).contains("disposition", "closed_at");
        assertThat(columnsOf("interface_outbox")).contains("locked_until");
        assertThat(columnsOf("business_clock")).contains("last_clock_at");
        assertThat(columnsOf("mrp_run")).contains("last_error");
        assertThat(columnsOf("goods_receipt")).contains("on_hand_after");
    }

    @Test
    void 스프링_배치_메타_테이블_9개가_있다() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name LIKE 'BATCH\\_%'",
                Integer.class);
        assertThat(count).isEqualTo(9);
    }

    @Test
    void 헬스_체크가_UP이다() {
        var response = rest.getForEntity("/actuator/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    private List<String> columnsOf(String table) {
        return jdbc.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ?",
                String.class, table);
    }
}
