package com.daun.simulator.agent;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.Suspect;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimStats;
import com.daun.simulator.engine.SimWorld;

/**
 * 품질 담당자(FR-SIM-15): 정각마다 의심 LOT을 조회하고, 처음 본 LOT은 24시간(가상) 뒤 품질 이슈로 등록한다.
 * 부품다있소는 의심 LOT을 자동으로 등록하지 않는다(담당자 판단, FR-QA-02). 그 담당자 역할이다.
 */
@Component
@Order(5)
public class QualityOfficerAgent implements Agent {

    public static final String MARK_SUSPECT = "SUSPECT_FOUND";
    public static final String MARK_ISSUE = "ISSUE_REGISTERED";

    private final int registerDelayHours;
    private final SimWorld world;
    private final Set<String> seen = new HashSet<>();

    public QualityOfficerAgent(SimProperties properties, SimWorld world) {
        this.registerDelayHours = properties.quality().registerDelayHours();
        this.world = world;
    }

    @Override
    public void start(SimContext context) {
        seen.clear();
        context.schedule(context.now(), "의심 LOT 조회", t -> poll(context, t));
    }

    private void poll(SimContext context, LocalDateTime at) {
        ApiResult<List<Suspect>> suspects = context.api().suspects(at);
        if (!suspects.ok()) {
            context.error("의심 LOT 조회", suspects);
        } else {
            for (Suspect suspect : suspects.body()) {
                if (seen.add(suspect.lotNo())) {
                    world.mark(at, MARK_SUSPECT, suspect.lotNo());
                    context.schedule(at.plusHours(registerDelayHours), "품질 이슈 등록 " + suspect.lotNo(),
                            t -> register(context, t, suspect));
                }
            }
        }
        context.schedule(at.plusHours(1), "의심 LOT 조회", t -> poll(context, t));
    }

    private void register(SimContext context, LocalDateTime at, Suspect suspect) {
        ApiResult<Void> result = context.api().registerIssue(at, suspect.lotNo(), "SERVICE_CLAIM",
                "최근 클레임 %d건".formatted(suspect.claimCount()));
        if (result.ok()) {
            context.stats().inc(SimStats.ISSUES);
            world.mark(at, MARK_ISSUE, suspect.lotNo());
            world.issue(at, suspect.lotNo(), suspect.itemCode());
        } else if (!result.hasError("ISSUE_ALREADY_OPEN")) {
            // 이미 열린 이슈가 있는 LOT(협력사가 먼저 통보한 경우 등)은 예상한 응답이다.
            context.error("품질 이슈 등록 " + suspect.lotNo(), result);
        }
    }
}
