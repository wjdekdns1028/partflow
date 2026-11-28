package com.daun.partflow.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 앱 내부 이벤트를 모아 두는 테스트용 수신기. 여러 스레드에서 나온 이벤트도 모은다
 * (@RecordApplicationEvents는 테스트 스레드의 이벤트만 기록한다).
 */
@Component
public class EventCollector {

    private final List<Object> events = new CopyOnWriteArrayList<>();

    @EventListener
    public void on(Object event) {
        if (event.getClass().getPackageName().startsWith("com.daun.partflow")) {
            events.add(event);
        }
    }

    public <T> List<T> of(Class<T> type) {
        return events.stream().filter(type::isInstance).map(type::cast).toList();
    }

    public void clear() {
        events.clear();
    }
}
