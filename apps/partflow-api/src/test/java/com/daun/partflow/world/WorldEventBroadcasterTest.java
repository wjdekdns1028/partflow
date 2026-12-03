package com.daun.partflow.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;

import com.daun.partflow.clock.domain.BusinessClock;
import com.daun.partflow.production.domain.ProductionEvents.LineResumed;
import com.daun.partflow.world.application.WorldEventBroadcaster;
import com.daun.partflow.world.domain.WorldEvent;

/** 방송기 단위 테스트: 봉투 모양과, 방송 실패가 업무 응답에 번지지 않는지. */
class WorldEventBroadcasterTest {

    private final SimpMessageSendingOperations messaging = mock(SimpMessageSendingOperations.class);
    private final BusinessClock businessClock = mock(BusinessClock.class);
    private final WorldEventBroadcaster broadcaster = new WorldEventBroadcaster(messaging, businessClock);

    @Test
    void 봉투에_eventId와_종류와_방송_시점의_업무_시각을_담아_world_토픽으로_보낸다() {
        when(businessClock.now()).thenReturn(LocalDateTime.parse("2026-12-02T09:00:00"));

        broadcaster.on(new LineResumed());

        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(messaging).convertAndSend(eq("/topic/world"), sent.capture());
        WorldEvent event = (WorldEvent) sent.getValue();
        assertThat(event.eventId()).hasSize(36);
        assertThat(event.type()).isEqualTo("LINE_RESUMED");
        assertThat(event.simTime()).isEqualTo("2026-12-02T09:00:00");
        assertThat(event.payload()).isEmpty();
    }

    @Test
    void 방송이_실패해도_예외를_밖으로_내지_않는다() {
        when(businessClock.now()).thenReturn(LocalDateTime.parse("2026-12-02T09:00:00"));
        doThrow(new MessageDeliveryException("브로커 전송 실패")).when(messaging)
                .convertAndSend(eq("/topic/world"), any(Object.class));

        assertThatCode(() -> broadcaster.on(new LineResumed())).doesNotThrowAnyException();
    }

    @Test
    void 업무_시계를_읽지_못해도_예외를_밖으로_내지_않는다() {
        when(businessClock.now()).thenThrow(new IllegalStateException("DB 연결 실패"));

        assertThatCode(() -> broadcaster.on(new LineResumed())).doesNotThrowAnyException();
    }
}
