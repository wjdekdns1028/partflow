package com.daun.partflow.mrp.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 앱 시작 때 RUNNING으로 남은 MRP 실행을 FAILED로 바꾼다.
 * 실행 중에 앱이 죽으면 RUNNING이 남아 이후 실행이 계속 409가 되기 때문이다.
 *
 * <p>부품다있소 API가 단일 인스턴스로 뜬다는 전제다. 여러 인스턴스를 띄우면
 * 다른 인스턴스가 돌리고 있는 실행을 FAILED로 만들 수 있다(요구사항 FR-MRP-05).
 */
@Component
public class StaleMrpRunCleaner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StaleMrpRunCleaner.class);

    private final MrpRunRecorder recorder;

    public StaleMrpRunCleaner(MrpRunRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public void run(ApplicationArguments args) {
        int cleaned = recorder.failStaleRuns();
        if (cleaned > 0) {
            log.warn("중단된 채 RUNNING으로 남은 MRP 실행 {}건을 FAILED로 바꿨습니다", cleaned);
        }
    }
}
