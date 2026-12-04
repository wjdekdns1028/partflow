package com.daun.simulator.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.daun.simulator.compare.CompareTable.Stat;

/** FR-KPI-11: 비교 표의 평균·최소·최대와 유리한 쪽 판정. */
class CompareTableTest {

    @Test
    void 평균과_최소_최대를_구하고_값이_없는_실행은_뺀다() {
        Stat stat = Stat.of(List.of(10.0, 20.0, Double.NaN, 60.0));

        assertThat(stat.mean()).isEqualTo(30.0);
        assertThat(stat.min()).isEqualTo(10.0);
        assertThat(stat.max()).isEqualTo(60.0);
        assertThat(stat.text()).isEqualTo("30.00 (10.00~60.00)");
        assertThat(Stat.of(List.of(Double.NaN)).text()).isEqualTo("-");
    }

    @Test
    void 유리한_쪽은_지표의_방향으로_정하고_불리해도_그대로_적는다() {
        assertThat(CompareTable.better(-4.76, true, "BASELINE 1.1", "PARTFLOW")).isEqualTo("BASELINE 1.1");
        assertThat(CompareTable.better(65, false, "BASELINE 1.1", "PARTFLOW")).isEqualTo("BASELINE 1.1");
        assertThat(CompareTable.better(-2.07, false, "BASELINE 1.1", "PARTFLOW")).isEqualTo("PARTFLOW");
        assertThat(CompareTable.better(0, true, "BASELINE 1.1", "PARTFLOW")).isEqualTo("같음");
        assertThat(CompareTable.better(-1, null, "BASELINE 1.1", "PARTFLOW")).isEqualTo("-");
    }

    @Test
    void 시드는_범위나_목록으로_준다() {
        assertThat(CompareRunner.seeds("42-45")).containsExactly(42L, 43L, 44L, 45L);
        assertThat(CompareRunner.seeds("42, 50")).containsExactly(42L, 50L);
        assertThat(CompareRunner.arg(new String[] {"--days=7"}, "days", "30")).isEqualTo("7");
        assertThat(CompareRunner.arg(new String[] {}, "days", "30")).isEqualTo("30");
    }
}
