package com.daun.partflow.clock.domain;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 시계가 MRP 경계를 넘었을 때 MRP를 돌려 달라고 부르는 창구.
 * clock이 mrp에 의존하지 않도록 인터페이스는 clock에 두고 구현은 mrp가 제공한다.
 */
public interface MrpTrigger {

    /** MRP 실행 결과 요약. status는 COMPLETED 또는 FAILED. */
    record Result(String runNo, String status) {
    }

    /** 동기로 실행하고 결과를 돌려준다. 실행하지 않았으면(비활성, 이미 실행 중) 빈 값. */
    Optional<Result> runAt(LocalDateTime baseAt);
}
