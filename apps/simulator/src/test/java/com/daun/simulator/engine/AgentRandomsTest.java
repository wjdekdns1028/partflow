package com.daun.simulator.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** FR-SIM-04: 난수는 에이전트마다 따로 두고, 마스터 시드와 에이전트 이름에서 파생한다. */
class AgentRandomsTest {

    private static List<Integer> draw(Random random, int count) {
        return IntStream.range(0, count).map(i -> random.nextInt(1_000_000)).boxed().toList();
    }

    @Test
    void 같은_시드와_같은_이름이면_같은_난수열이다() {
        assertThat(draw(new AgentRandoms(42).of("dealer"), 20)).isEqualTo(draw(new AgentRandoms(42).of("dealer"), 20));
    }

    @Test
    void 이름이_다르면_난수열이_다르다() {
        AgentRandoms randoms = new AgentRandoms(42);
        assertThat(draw(randoms.of("dealer"), 20)).isNotEqualTo(draw(randoms.of("line"), 20));
    }

    @Test
    void 마스터_시드가_다르면_난수열이_다르다() {
        assertThat(draw(new AgentRandoms(42).of("dealer"), 20)).isNotEqualTo(draw(new AgentRandoms(43).of("dealer"), 20));
    }

    @Test
    void 한_에이전트가_난수를_더_써도_다른_에이전트의_난수열은_바뀌지_않는다() {
        AgentRandoms quiet = new AgentRandoms(42);
        List<Integer> expected = draw(quiet.of("supplier:SUP-04"), 20);

        AgentRandoms busy = new AgentRandoms(42);
        draw(busy.of("dealer"), 1000);          // 딜러가 난수를 1,000번 더 쓴다
        draw(busy.of("supplier:SUP-01"), 7);

        assertThat(draw(busy.of("supplier:SUP-04"), 20)).isEqualTo(expected);
    }

    @Test
    void 같은_이름으로_다시_부르면_난수열을_처음부터가_아니라_이어서_준다() {
        AgentRandoms split = new AgentRandoms(42);
        List<Integer> firstHalf = draw(split.of("dealer"), 5);
        List<Integer> secondHalf = draw(split.of("dealer"), 5);

        List<Integer> whole = draw(new AgentRandoms(42).of("dealer"), 10);
        assertThat(firstHalf).isEqualTo(whole.subList(0, 5));
        assertThat(secondHalf).isEqualTo(whole.subList(5, 10));
    }

    @Test
    void 이름이_비슷해도_시드가_겹치지_않는다() {
        // 단순 덧셈·XOR 파생이면 (42, "ab")와 (43, "aa")처럼 겹치는 조합이 생긴다.
        assertThat(draw(new AgentRandoms(1).of("supplier:SUP-01"), 10))
                .isNotEqualTo(draw(new AgentRandoms(1).of("supplier:SUP-02"), 10));
        assertThat(draw(new AgentRandoms(12).of("3"), 10)).isNotEqualTo(draw(new AgentRandoms(1).of("23"), 10));
    }
}
