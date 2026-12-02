package com.daun.mockerp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 장애 판정은 (시드, 멱등키, 시도 번호)만으로 정해진다. */
class FaultDeciderTest {

    @Test
    void 같은_입력이면_결과가_항상_같다() {
        for (int i = 0; i < 100; i++) {
            String key = "PURCHASE_ORDER-" + i;
            assertThat(FaultDecider.shouldFail(42, key, 1, 0.3)).isEqualTo(FaultDecider.shouldFail(42, key, 1, 0.3));
        }
    }

    @Test
    void 판정_순서가_달라도_같은_전표의_같은_시도는_결과가_같다() {
        // 앞에서부터 판정한 것과 뒤에서부터 판정한 것이 같다: 도착 순서와 무관하다는 뜻이다.
        List<Boolean> forward = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            forward.add(FaultDecider.shouldFail(7, "GOODS_RECEIPT-" + i, 2, 0.3));
        }
        for (int i = 199; i >= 0; i--) {
            assertThat(FaultDecider.shouldFail(7, "GOODS_RECEIPT-" + i, 2, 0.3)).isEqualTo(forward.get(i));
        }
    }

    @Test
    void 시드나_시도_번호가_다르면_다른_판정_열이_나온다() {
        assertThat(pattern(1, 1)).isNotEqualTo(pattern(2, 1));   // 시드가 다름
        assertThat(pattern(1, 1)).isNotEqualTo(pattern(1, 2));   // 시도 번호가 다름
    }

    @Test
    void 실패_비율은_failRate에_가깝다() {
        int failures = 0;
        int total = 20_000;
        for (int i = 0; i < total; i++) {
            if (FaultDecider.shouldFail(42, "PURCHASE_ORDER-" + i, 1, 0.3)) {
                failures++;
            }
        }
        assertThat(failures / (double) total).isBetween(0.28, 0.32);
    }

    @Test
    void failRate가_0이면_실패하지_않고_1이면_항상_실패한다() {
        for (int i = 0; i < 100; i++) {
            assertThat(FaultDecider.shouldFail(42, "K-" + i, 1, 0.0)).isFalse();
            assertThat(FaultDecider.shouldFail(42, "K-" + i, 1, 1.0)).isTrue();
        }
    }

    private static List<Boolean> pattern(long seed, int attempt) {
        List<Boolean> result = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            result.add(FaultDecider.shouldFail(seed, "PURCHASE_ORDER-" + i, attempt, 0.3));
        }
        return result;
    }
}
