package com.daun.simulator.e2e;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.MySQLContainer;

import com.daun.partflow.PartflowApplication;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * 완주 테스트에서 실제 부품다있소 앱(apps/partflow-api)을 같은 JVM 안에 임의 포트로 띄운다.
 * 시뮬레이터와는 별도의 스프링 컨텍스트이고, 둘은 HTTP로만 통신한다(운영과 같다).
 * DB는 이 테스트 전용 MySQL 컨테이너다. 테스트도 부품다있소의 DB를 직접 읽지 않고 API와 이벤트만 본다.
 */
public final class PartflowServer {

    private static PartflowServer shared;

    /** 부품다있소가 발행한 도메인 이벤트(커밋 전후와 무관하게 발행 시점에 기록). */
    public final List<Object> events = new CopyOnWriteArrayList<>();

    private final MySQLContainer<?> mysql;
    private final ConfigurableApplicationContext context;
    private final String baseUrl;
    private final RestClient http;

    /** 완주 테스트 세 개가 함께 쓴다. MySQL과 부품다있소는 한 번만 뜬다. */
    public static synchronized PartflowServer shared() {
        if (shared == null) {
            shared = new PartflowServer(true, false);
        }
        return shared;
    }

    /**
     * 따로 쓰는 부품다있소와 MySQL을 하나 더 띄운다. 다 쓰면 close()로 내린다.
     *
     * @param mrpEnabled false면 시계가 MRP를 부르지 않는다(BASELINE 모드, 요구사항 10.1)
     * @param quiet      true면 경고 이상만 로그에 남긴다(비교 실행은 수십만 건을 호출한다)
     */
    public static PartflowServer start(boolean mrpEnabled, boolean quiet) {
        return new PartflowServer(mrpEnabled, quiet);
    }

    @SuppressWarnings("resource")
    private PartflowServer(boolean mrpEnabled, boolean quiet) {
        this.mysql = new MySQLContainer<>("mysql:8.0");
        mysql.start();      // 닫지 않아도 JVM이 끝날 때 Testcontainers가 지운다
        ApplicationListener<PayloadApplicationEvent<?>> collector = event -> events.add(event.getPayload());
        this.context = new SpringApplicationBuilder(PartflowApplication.class)
                .listeners(collector)
                .run(
                        "--spring.config.name=application",
                        // local 프로필: 시뮬레이터용 시드(48대분)와 POST /api/admin/reset
                        "--spring.profiles.active=local",
                        "--server.port=0",
                        "--spring.datasource.url=" + mysql.getJdbcUrl(),
                        "--spring.datasource.username=" + mysql.getUsername(),
                        "--spring.datasource.password=" + mysql.getPassword(),
                        // 가상 ERP 없이 돈다. Outbox는 쌓이기만 한다.
                        "--partflow.erp.relay.enabled=false",
                        "--partflow.mrp.enabled=" + mrpEnabled,
                        "--logging.level.root=" + (quiet ? "WARN" : "INFO"),
                        "--spring.main.banner-mode=off",
                        "--spring.jmx.enabled=false");
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        this.baseUrl = "http://localhost:" + port;
        this.http = RestClient.builder().baseUrl(baseUrl).build();
    }

    public void close() {
        context.close();
        mysql.stop();
    }

    public String baseUrl() {
        return baseUrl;
    }

    public JsonNode get(String uri) {
        return http.get().uri(uri).retrieve().body(JsonNode.class);
    }

    /** 그 이름(클래스의 단순 이름)의 이벤트 수. 예: "LineStopped" */
    public long count(String eventName) {
        return events.stream().filter(e -> e.getClass().getSimpleName().equals(eventName)).count();
    }

    public <T> List<T> eventsOf(Class<T> type) {
        return events.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
