package com.daun.partflow.integration.application;

import com.daun.partflow.integration.application.OutboxClaimer.Claimed;
import com.daun.partflow.integration.infra.ErpClient;
import com.daun.partflow.integration.infra.ErpClient.Outcome;
import com.daun.partflow.integration.infra.ErpClient.SendResult;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Outbox Relay(FR-ERP-01): 전송 대기 행을 ERP로 보낸다. 잠금과 전송을 분리한 세 단계다.
 * <ol>
 *   <li>짧은 트랜잭션: 보낼 행을 집어 SENDING으로 바꾼다({@link OutboxClaimer}).</li>
 *   <li>트랜잭션 밖: HTTP로 보낸다. 동시에 parallelism건까지.</li>
 *   <li>짧은 트랜잭션: 결과를 기록한다({@link OutboxRecorder}).</li>
 * </ol>
 * 이 클래스에는 트랜잭션을 걸지 않는다(2단계가 트랜잭션 밖이어야 한다).
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxClaimer claimer;
    private final OutboxRecorder recorder;
    private final ErpClient erpClient;
    private final ExecutorService senders;

    public OutboxRelay(OutboxClaimer claimer, OutboxRecorder recorder, ErpClient erpClient,
            ErpProperties properties) {
        this.claimer = claimer;
        this.recorder = recorder;
        this.erpClient = erpClient;
        // 스레드 수가 곧 동시 전송 수다.
        this.senders = Executors.newFixedThreadPool(properties.relay().parallelism(), runnable -> {
            Thread thread = new Thread(runnable, "erp-relay-sender");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** 한 번 돈다: 한 묶음을 집어 보내고 기록한다. 집은 건수를 돌려준다. */
    public int runOnce() {
        List<Claimed> claimed = claimer.claim();
        if (claimed.isEmpty()) {
            return 0;
        }
        List<Callable<SendResult>> calls = new ArrayList<>();
        for (Claimed row : claimed) {
            calls.add(() -> erpClient.send(row.idempotencyKey(), row.eventType(), row.payloadJson()));
        }
        try {
            List<Future<SendResult>> futures = senders.invokeAll(calls);
            for (int i = 0; i < claimed.size(); i++) {
                recorder.record(claimed.get(i).id(), resultOf(futures.get(i)));
            }
        } catch (InterruptedException e) {
            // 기록하지 못한 행은 SENDING으로 남고, locked_until이 지나면 다시 대상이 된다.
            Thread.currentThread().interrupt();
        }
        return claimed.size();
    }

    private SendResult resultOf(Future<SendResult> future) throws InterruptedException {
        try {
            return future.get();
        } catch (java.util.concurrent.ExecutionException e) {
            log.error("ERP 전송 중 예상하지 못한 오류", e.getCause());
            return new SendResult(Outcome.RETRYABLE, null, String.valueOf(e.getCause()), 0);
        }
    }

    @PreDestroy
    void shutdown() {
        senders.shutdownNow();
    }
}
