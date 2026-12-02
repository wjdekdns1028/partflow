package com.daun.partflow.support;

import com.daun.mockerp.MockErpApplication;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.MySQLContainer;

/**
 * 테스트에서 실제 가상 ERP 앱(apps/mock-erp)을 같은 JVM 안에 임의 포트로 띄운다.
 * 부품다있소와는 별도의 스프링 컨텍스트이고, 둘은 HTTP로만 통신한다(운영과 같다).
 * DB는 같은 MySQL 컨테이너의 erp 스키마를 따로 쓴다.
 */
public class MockErpServer implements AutoCloseable {

    private final ConfigurableApplicationContext context;
    private final RestClient http;
    private final JdbcTemplate erpJdbc;
    private final String baseUrl;

    public MockErpServer(MySQLContainer<?> mysql) {
        String erpUrl = createErpSchema(mysql);
        // 실행 인자로 넘긴다: 가상 ERP의 설정 파일(mock-erp.yml)에 있는 값보다 우선해야 한다.
        this.context = MockErpApplication.builder()
                .run(
                        "--server.port=0",
                        "--spring.datasource.url=" + erpUrl,
                        "--spring.datasource.username=root",
                        "--spring.datasource.password=" + mysql.getPassword(),
                        "--spring.main.banner-mode=off",
                        "--spring.jmx.enabled=false",
                        // 이 JVM의 클래스패스에는 부품다있소의 라이브러리(JPA, MyBatis, Batch, springdoc)도 있다.
                        // 가상 ERP는 그것들을 쓰지 않으므로 자동 설정에서 뺀다.
                        "--spring.autoconfigure.exclude=" + String.join(",",
                                "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration",
                                "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration",
                                "org.springframework.boot.autoconfigure.batch.BatchAutoConfiguration",
                                "org.mybatis.spring.boot.autoconfigure.MybatisAutoConfiguration"),
                        "--springdoc.api-docs.enabled=false",
                        "--springdoc.swagger-ui.enabled=false");
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        this.baseUrl = "http://localhost:" + port;
        this.http = RestClient.builder().baseUrl(baseUrl).build();
        this.erpJdbc = context.getBean(JdbcTemplate.class);
    }

    private static String createErpSchema(MySQLContainer<?> mysql) {
        try (Connection connection = DriverManager.getConnection(mysql.getJdbcUrl(), "root", mysql.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS erp CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        } catch (Exception e) {
            throw new IllegalStateException("erp 스키마를 만들지 못했습니다", e);
        }
        String url = mysql.getJdbcUrl();
        return url.substring(0, url.lastIndexOf('/') + 1) + "erp";
    }

    public String baseUrl() {
        return baseUrl;
    }

    /** PUT /erp/admin/faults. 키별 시도 횟수도 초기화된다. */
    public void faults(double failRate, String mode, int latencyMs, long seed) {
        http.put().uri("/erp/admin/faults").contentType(MediaType.APPLICATION_JSON)
                .body("{\"failRate\":%s,\"mode\":\"%s\",\"latencyMs\":%d,\"seed\":%d}".formatted(failRate, mode, latencyMs, seed))
                .retrieve().toBodilessEntity();
    }

    public void noFaults() {
        faults(0.0, "ERROR_500", 0, 0);
    }

    /** GET /erp/api/documents/count: 가상 ERP가 멱등키 기준으로 저장한 전표 수. */
    public long documentCount() {
        Map<?, ?> body = http.get().uri("/erp/api/documents/count").retrieve().body(Map.class);
        return ((Number) body.get("count")).longValue();
    }

    /** 가상 ERP가 저장한 전표의 payload 한 값을 읽는다(검증용). */
    public String payloadValue(String idempotencyKey, String jsonPath) {
        return erpJdbc.queryForObject(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(payload, ?)) FROM erp_document WHERE idempotency_key = ?",
                String.class, jsonPath, idempotencyKey);
    }

    /** 전표를 모두 지우고 장애 주입을 끈다. 테스트 사이의 초기화용(가상 ERP에는 삭제 API가 없다). */
    public void reset() {
        erpJdbc.update("DELETE FROM erp_document");
        noFaults();
    }

    @Override
    public void close() {
        context.close();
    }
}
