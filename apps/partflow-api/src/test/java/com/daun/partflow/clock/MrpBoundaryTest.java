package com.daun.partflow.clock;

import static org.assertj.core.api.Assertions.assertThat;

import com.daun.partflow.clock.domain.MrpBoundary;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FR-CLK-03: 직전 시각 < 경계(00·06·12·18시) ≤ 이번 시각이면 경계를 넘은 것이다. */
class MrpBoundaryTest {

    @ParameterizedTest(name = "{0} → {1} : {2}")
    @CsvSource({
            "2026-12-01T06:00, 2026-12-01T07:00, false",   // 경계 위에서 출발, 다음 경계 전
            "2026-12-01T11:00, 2026-12-01T12:00, true",    // 12시에 닿음
            "2026-12-01T11:00, 2026-12-01T11:59, false",
            "2026-12-01T12:00, 2026-12-01T12:00, false",   // 같은 시각을 다시 보냄(배속 변경)
            "2026-12-01T12:00, 2026-12-01T13:00, false",   // 12시는 이미 지난 경계
            "2026-12-01T17:00, 2026-12-01T18:00, true",
            "2026-12-01T23:00, 2026-12-02T00:00, true",    // 자정
            "2026-12-01T23:00, 2026-12-02T01:00, true",
            "2026-12-01T06:00, 2026-12-02T09:00, true",    // 경계를 여러 개 넘음
            "2026-12-01T10:30, 2026-12-01T12:30, true"     // 정각이 아니어도 판정
    })
    void 경계를_넘었는지_판정한다(LocalDateTime previous, LocalDateTime current, boolean expected) {
        assertThat(MrpBoundary.crossed(previous, current)).isEqualTo(expected);
    }

    @Test
    void 직전_시각이_없으면_넘지_않은_것이다() {
        assertThat(MrpBoundary.crossed(null, LocalDateTime.of(2026, 12, 1, 12, 0))).isFalse();
    }
}
