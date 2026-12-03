package com.daun.simulator.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.daun.simulator.config.SimProperties;

/** FR-SIM-13: 06:00~22:00 가동, 택트 60분, 재고 부족이면 15분 뒤. 다음 시각이 22:00 이후면 다음 날 06:00. */
class LineScheduleTest {

    private static final SimProperties.Line LINE = new SimProperties.Line(6, 22, 60, 15);

    private static LocalDateTime t(String text) {
        return LocalDateTime.parse(text);
    }

    @Test
    void 택트_뒤의_시각이_가동_시간_안이면_그_시각이다() {
        assertThat(LineSchedule.nextAt(t("2026-12-01T06:00:00"), 60, LINE)).isEqualTo(t("2026-12-01T07:00:00"));
        assertThat(LineSchedule.nextAt(t("2026-12-01T20:00:00"), 60, LINE)).isEqualTo(t("2026-12-01T21:00:00"));
    }

    @Test
    void 마지막_택트_21시_다음은_다음_날_06시다() {
        // 하루 최대 16대: 06시부터 21시까지
        assertThat(LineSchedule.nextAt(t("2026-12-01T21:00:00"), 60, LINE)).isEqualTo(t("2026-12-02T06:00:00"));
    }

    @Test
    void 재시도는_15분_뒤다() {
        assertThat(LineSchedule.nextAt(t("2026-12-01T10:00:00"), 15, LINE)).isEqualTo(t("2026-12-01T10:15:00"));
        assertThat(LineSchedule.nextAt(t("2026-12-01T21:30:00"), 15, LINE)).isEqualTo(t("2026-12-01T21:45:00"));
    }

    @Test
    void 재시도_시각이_22시면_다음_날_06시다() {
        assertThat(LineSchedule.nextAt(t("2026-12-01T21:45:00"), 15, LINE)).isEqualTo(t("2026-12-02T06:00:00"));
    }

    @Test
    void 재시도에서_이어진_택트가_22시를_넘겨도_다음_날_06시다() {
        assertThat(LineSchedule.nextAt(t("2026-12-01T21:15:00"), 60, LINE)).isEqualTo(t("2026-12-02T06:00:00"));
    }

    @Test
    void 월말에도_다음_날로_넘어간다() {
        assertThat(LineSchedule.nextAt(t("2026-12-31T21:00:00"), 60, LINE)).isEqualTo(t("2027-01-01T06:00:00"));
    }

    @Test
    void 첫_시도는_가동_시간_안이면_그_시각이고_밖이면_다음_가동_시작이다() {
        assertThat(LineSchedule.firstAt(t("2026-12-01T06:00:00"), LINE)).isEqualTo(t("2026-12-01T06:00:00"));
        assertThat(LineSchedule.firstAt(t("2026-12-01T13:20:00"), LINE)).isEqualTo(t("2026-12-01T13:20:00"));
        assertThat(LineSchedule.firstAt(t("2026-12-01T03:00:00"), LINE)).isEqualTo(t("2026-12-01T06:00:00"));
        assertThat(LineSchedule.firstAt(t("2026-12-01T22:00:00"), LINE)).isEqualTo(t("2026-12-02T06:00:00"));
        assertThat(LineSchedule.firstAt(t("2026-12-01T23:30:00"), LINE)).isEqualTo(t("2026-12-02T06:00:00"));
    }
}
