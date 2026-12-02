package com.daun.partflow.support;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 테스트용 STOMP 클라이언트. 3D 월드처럼 실제 포트의 /ws에 연결해 /topic/world를 구독한다.
 *
 * <p>"정확히 N개"를 확인하려면 더 올 이벤트가 없다는 것을 알아야 한다. 방송은 요청을 처리한 스레드가
 * 커밋 직후에 하고, 서버는 한 연결 안에서 방송 순서를 지킨다. 그래서 요청이 끝난 뒤 테스트가 표식 메시지를
 * 하나 보내고 그 표식이 올 때까지 읽으면, 그 앞에 온 것이 그 요청들이 낸 이벤트의 전부다.
 */
public class WorldClient implements AutoCloseable {

    private static final String TOPIC = "/topic/world";
    private static final String MARKER = "TEST_MARKER";

    private final BlockingQueue<JsonNode> received = new LinkedBlockingQueue<>();
    private final SimpMessagingTemplate messaging;
    private final WebSocketStompClient stomp;
    private final StompSession session;

    private WorldClient(int port, String origin, SimpMessagingTemplate messaging, ObjectMapper objectMapper)
            throws Exception {
        this.messaging = messaging;
        this.stomp = new WebSocketStompClient(new StandardWebSocketClient());
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        if (origin != null) {
            handshake.setOrigin(origin);
        }
        this.session = stomp.connectAsync("ws://localhost:" + port + "/ws", handshake,
                new StompSessionHandlerAdapter() {
                }).get(5, TimeUnit.SECONDS);
        session.subscribe(TOPIC, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                try {
                    received.add(objectMapper.readTree((byte[]) payload));
                } catch (IOException e) {
                    throw new IllegalStateException("이벤트를 JSON으로 읽지 못했습니다", e);
                }
            }
        });
        awaitSubscribed();
    }

    public static WorldClient connect(int port, SimpMessagingTemplate messaging, ObjectMapper objectMapper)
            throws Exception {
        return new WorldClient(port, null, messaging, objectMapper);
    }

    /** 브라우저처럼 Origin 헤더를 붙여 연결한다. */
    public static WorldClient connect(int port, String origin, SimpMessagingTemplate messaging,
            ObjectMapper objectMapper) throws Exception {
        return new WorldClient(port, origin, messaging, objectMapper);
    }

    /** 지금까지의 요청이 낸 이벤트를 전부, 받은 순서대로 돌려준다. */
    public List<JsonNode> drain() throws InterruptedException {
        String marker = UUID.randomUUID().toString();
        messaging.convertAndSend(TOPIC, Map.of("type", MARKER, "eventId", marker));
        List<JsonNode> events = new ArrayList<>();
        while (true) {
            JsonNode event = received.poll(5, TimeUnit.SECONDS);
            if (event == null) {
                throw new IllegalStateException("표식 메시지를 받지 못했습니다(연결이 끊겼을 수 있습니다)");
            }
            if (MARKER.equals(event.get("type").asText())) {
                if (marker.equals(event.get("eventId").asText())) {
                    return events;
                }
                continue;   // 구독 확인용으로 보냈던 표식
            }
            events.add(event);
        }
    }

    /** 지금까지의 요청이 낸 이벤트 중 그 종류만. */
    public List<JsonNode> drain(String type) throws InterruptedException {
        return drain().stream().filter(event -> type.equals(event.get("type").asText())).toList();
    }

    /** 구독 요청이 서버에서 처리될 때까지 기다린다. 표식을 보내 보고, 하나라도 돌아오면 구독이 된 것이다. */
    private void awaitSubscribed() throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            messaging.convertAndSend(TOPIC, Map.of("type", MARKER, "eventId", "subscribe-check"));
            if (received.poll(100, TimeUnit.MILLISECONDS) != null) {
                return;
            }
        }
        throw new IllegalStateException("/topic/world 구독이 5초 안에 확인되지 않았습니다");
    }

    @Override
    public void close() {
        if (session.isConnected()) {
            session.disconnect();
        }
        stomp.stop();
    }
}
