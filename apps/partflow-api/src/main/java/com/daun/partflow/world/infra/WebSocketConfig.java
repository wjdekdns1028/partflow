package com.daun.partflow.world.infra;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * 실시간 방송 설정(요구사항 6.1, 7.1). 3D 월드는 /ws로 연결해 /topic/world를 구독한다.
 * 브로커는 메모리 단순 브로커다. 클라이언트가 서버로 보내는 메시지는 없어서 수신 경로는 만들지 않는다.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final WorldProperties properties;

    public WebSocketConfig(WorldProperties properties) {
        this.properties = properties;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Origin 헤더가 있는 요청(브라우저)은 허용 목록에 있을 때만 연결된다.
        registry.addEndpoint("/ws").setAllowedOrigins(properties.allowedOrigins().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        // 한 연결 안에서는 방송한 순서대로 나가게 한다(트럭 출발 → 입고가 뒤바뀌지 않도록).
        registry.setPreservePublishOrder(true);
    }
}
