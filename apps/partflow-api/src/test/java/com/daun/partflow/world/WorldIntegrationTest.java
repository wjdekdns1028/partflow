package com.daun.partflow.world;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.daun.partflow.production.ProductionIntegrationTest;
import com.daun.partflow.support.WorldClient;

/**
 * 방송 테스트의 바탕. 실제 포트를 열고, 테스트마다 STOMP 클라이언트 하나가 /topic/world를 구독한다.
 * 요청은 다른 통합 테스트처럼 MockMvc로 보낸다(같은 앱이 처리하므로 방송은 실제 연결로 나간다).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class WorldIntegrationTest extends ProductionIntegrationTest {

    @LocalServerPort
    protected int port;

    @Autowired
    protected SimpMessagingTemplate messaging;

    protected WorldClient world;

    @BeforeEach
    void connectWorld() throws Exception {
        world = WorldClient.connect(port, messaging, objectMapper);
    }

    @AfterEach
    void disconnectWorld() {
        if (world != null) {
            world.close();
        }
    }
}
