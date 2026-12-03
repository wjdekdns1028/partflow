package com.daun.simulator.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.daun.simulator.config.SimProperties;

import jakarta.annotation.PreDestroy;

/**
 * 스텝을 배속에 맞춰 반복하는 스레드. 스텝 사이 실제 간격은 1초 ÷ 배속이고, 스텝이 그보다 오래 걸리면
 * 건너뛰지 않고 느려진다(FR-SIM-01). MAX는 쉬지 않는다.
 */
@Component
public class SimLoop {

    private static final Logger log = LoggerFactory.getLogger(SimLoop.class);
    private static final long IDLE_MILLIS = 100;

    private final SimEngine engine;
    private final SimProperties properties;
    private volatile boolean running;
    private Thread thread;

    public SimLoop(SimEngine engine, SimProperties properties) {
        this.engine = engine;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (properties.resetOnStart()) {
            engine.reset();
        }
        if (!properties.loopEnabled()) {
            return;
        }
        running = true;
        thread = new Thread(this::loop, "sim-loop");
        thread.setDaemon(true);
        thread.start();
    }

    private void loop() {
        try {
            while (running) {
                Speed speed = engine.speed();
                if (speed.paused()) {
                    Thread.sleep(IDLE_MILLIS);
                    continue;
                }
                long started = System.nanoTime();
                engine.step();
                long rest = speed.stepDelayMillis() - (System.nanoTime() - started) / 1_000_000;
                if (rest > 0) {
                    Thread.sleep(rest);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.error("스텝 루프가 예상하지 못한 오류로 끝났습니다", e);
        }
    }

    @PreDestroy
    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }
}
