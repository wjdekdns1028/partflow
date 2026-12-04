package com.daun.simulator.agent;

import java.time.LocalDateTime;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.Vehicle;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;

/**
 * 생산 라인(FR-SIM-13): 가동 시간에 택트마다 사양을 정하지 않고 차 생산을 요청한다. 시도 하나가 끝나면 다음
 * 시도를 잡는다. 성공이나 NO_OPEN_PLAN이면 택트(60분) 뒤, INSUFFICIENT_STOCK이면 15분 뒤.
 *
 * <p>라인 정지·재개 횟수는 응답으로 센다: 재고 부족이 처음 나오면 정지, 그 뒤 처음 성공하면 재개. 부품다있소가
 * LINE_STOPPED·LINE_RESUMED를 내는 조건과 같다(FR-PRD-03·04). 라인 상태 자체는 부품다있소가 기준이다.
 */
@Component
@Order(3)
public class LineAgent implements Agent {

    public static final String MARK_STOPPED = "LINE_STOPPED";
    public static final String MARK_RESUMED = "LINE_RESUMED";

    private final SimProperties.Line line;
    private final SimWorld world;
    private final ServiceShopAgent serviceShop;
    private boolean starved;

    public LineAgent(SimProperties properties, SimWorld world, ServiceShopAgent serviceShop) {
        this.line = properties.line();
        this.world = world;
        this.serviceShop = serviceShop;
    }

    @Override
    public void start(SimContext context) {
        starved = false;
        context.schedule(LineSchedule.firstAt(context.now(), line), "생산", t -> attempt(context, t));
    }

    private void attempt(SimContext context, LocalDateTime at) {
        ApiResult<Vehicle> result = context.api().produce(at);
        int minutes = line.taktMinutes();
        if (result.ok()) {
            context.stats().inc(SimStats.PRODUCED);
            world.kpi().produced(at, result.body().specCode(), result.body().planNo());
            if (starved) {
                starved = false;
                world.kpi().lineResumed(at);
                context.stats().inc(SimStats.LINE_RESUMES);
                world.mark(at, MARK_RESUMED, result.body().vin());
            }
            serviceShop.onProduced(context, at, result.body());
        } else if (result.hasError("INSUFFICIENT_STOCK")) {
            if (!starved) {
                starved = true;
                world.kpi().lineStopped(at);
                context.stats().inc(SimStats.LINE_STOPS);
                world.mark(at, MARK_STOPPED, result.errorMessage());
            }
            world.shortage(context, at, result.missingItems());
            minutes = line.retryMinutes();
        } else if (!result.hasError("NO_OPEN_PLAN")) {
            context.error("차 생산", result);
        }
        context.schedule(LineSchedule.nextAt(at, minutes, line), "생산", t -> attempt(context, t));
    }
}
