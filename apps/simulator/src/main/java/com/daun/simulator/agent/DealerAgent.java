package com.daun.simulator.agent;

import java.time.LocalDateTime;
import java.util.Random;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.Plan;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;

/**
 * 딜러(FR-SIM-10): 매일 00:00에 주문(생산계획)을 넣는다. STD 9~12대, PRM 3~5대, 납기는 다다음 날 22:00.
 * 초기화 직후에도 한 번 넣는다(납기는 다음 날 22:00). 첫날부터 라인이 돌 계획이 있어야 한다.
 */
@Component
@Order(1)
public class DealerAgent implements Agent {

    public static final String MARK_ORDER = "DEALER_ORDER";
    static final String RANDOM = "dealer";

    private final SimProperties.Dealer dealer;

    private final SimWorld world;

    @Autowired
    public DealerAgent(SimProperties properties, SimWorld world) {
        this.dealer = properties.dealer();
        this.world = world;
    }

    /** 세계 상태 없이(단위 테스트). 주문만 넣고 기록은 남기지 않는다. */
    public DealerAgent(SimProperties properties) {
        this(properties, null);
    }

    @Override
    public void start(SimContext context) {
        LocalDateTime at = context.now();
        // 첫 주문은 예약하지 않고 바로 넣는다(초기화의 일부, 5.5).
        Random random = context.random(RANDOM);
        LocalDateTime dueAt = at.toLocalDate().plusDays(1).atTime(22, 0);
        int std = draw(random, dealer.stdMin(), dealer.stdMax());
        int prm = draw(random, dealer.prmMin(), dealer.prmMax());
        plan(context, at, dealer.stdSpec(), std, dueAt);
        plan(context, at, dealer.prmSpec(), prm, dueAt);

        context.schedule(at.toLocalDate().plusDays(1).atStartOfDay(), "딜러 일일 주문", t -> daily(context, t));
    }

    /**
     * 수량만 정하고, 주문은 사양마다 작업을 따로 잡는다. 한 작업이 호출 하나만 하게 해서, 부품다있소가 응답하지
     * 않아 그 작업을 다시 실행할 때 이미 넣은 주문을 또 넣지 않게 한다.
     */
    private void daily(SimContext context, LocalDateTime at) {
        Random random = context.random(RANDOM);
        LocalDateTime dueAt = at.toLocalDate().plusDays(2).atTime(22, 0);
        int std = draw(random, dealer.stdMin(), dealer.stdMax());
        int prm = draw(random, dealer.prmMin(), dealer.prmMax());
        context.schedule(at, "딜러 주문 " + dealer.stdSpec(), t -> plan(context, t, dealer.stdSpec(), std, dueAt));
        context.schedule(at, "딜러 주문 " + dealer.prmSpec(), t -> plan(context, t, dealer.prmSpec(), prm, dueAt));
        context.schedule(at.plusDays(1), "딜러 일일 주문", t -> daily(context, t));
    }

    private void plan(SimContext context, LocalDateTime at, String specCode, int qty, LocalDateTime dueAt) {
        ApiResult<Plan> result = context.api().createPlan(at, specCode, qty, dueAt);
        if (!result.ok()) {
            context.error("생산계획 등록 %s %d대".formatted(specCode, qty), result);
            return;
        }
        context.stats().inc(SimStats.PLANS);
        if (world != null && result.body() != null) {
            world.kpi().planCreated(result.body().planNo(), qty, dueAt);
            world.mark(at, MARK_ORDER, "%s %d대 납기 %s".formatted(specCode, qty, dueAt));
        }
        context.stats().add(SimStats.PLANNED_VEHICLES, qty);
    }

    private static int draw(Random random, int min, int max) {
        return min + random.nextInt(max - min + 1);
    }
}
