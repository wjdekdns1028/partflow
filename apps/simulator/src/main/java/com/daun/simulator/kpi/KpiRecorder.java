package com.daun.simulator.kpi;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.daun.simulator.client.ApiResult;
import com.daun.simulator.client.PartflowDtos.Kpi;
import com.daun.simulator.client.PartflowDtos.Stock;
import com.daun.simulator.client.PartflowDtos.TraceRange;
import com.daun.simulator.config.MeasureProperties;
import com.daun.simulator.config.MeasureProperties.Mode;
import com.daun.simulator.config.SimProperties;
import com.daun.simulator.engine.Agent;
import com.daun.simulator.engine.SimContext;
import com.daun.simulator.engine.SimWorld;
import com.daun.simulator.engine.SimWorld.Issue;
import com.daun.simulator.engine.SimWorld.LotInfo;

/**
 * KPI 기록(FR-KPI-10, 12): 가상 정각마다 재고 금액과 리콜 대상을 조회해 장부에 한 점을 쌓고, 부품다있소에
 * 실적을 보낸다. 실행이 끝나면 리포트를 저장한다. 난수를 쓰지 않아 다른 에이전트의 흐름을 바꾸지 않는다.
 *
 * <p>조회와 전송을 작업 두 개로 나눈다. 조회가 실패해 작업을 다시 실행해도 장부에 두 번 쌓이지 않고,
 * 전송만 다시 실행해도 같은 값을 보낸다.
 */
@Component
@Order(10)
public class KpiRecorder implements Agent {

    private static final Logger log = LoggerFactory.getLogger(KpiRecorder.class);

    private final SimProperties properties;
    private final MeasureProperties measure;
    private final SimWorld world;
    private final KpiReports reports;
    /** 기준 방식에서 리콜 대상으로 센 차(합집합). */
    private final Set<String> recallVins = new HashSet<>();
    private int countedIssues;
    private long lastInventoryValue;

    public KpiRecorder(SimProperties properties, MeasureProperties measure, SimWorld world, KpiReports reports) {
        this.properties = properties;
        this.measure = measure;
        this.world = world;
        this.reports = reports;
    }

    @Override
    public void start(SimContext context) {
        recallVins.clear();
        countedIssues = 0;
        lastInventoryValue = 0;
        context.schedule(context.now().plusHours(1), "KPI 기록", t -> record(context, t));
    }

    private void record(SimContext context, LocalDateTime at) {
        ApiResult<List<Stock>> stock = context.api().inventory();
        if (stock.ok()) {
            lastInventoryValue = inventoryValue(stock.body());
        } else {
            context.error("재고 조회", stock);
        }
        recount(context);
        KpiPoint point = world.kpi().sample(at, lastInventoryValue);
        context.schedule(at, "KPI 전송", t -> send(context, t, point));
        context.schedule(at.plusHours(1), "KPI 기록", t -> record(context, t));
    }

    private void send(SimContext context, LocalDateTime at, KpiPoint point) {
        ApiResult<Void> result = context.api().kpi(at, new Kpi(measure.mode().name(), properties.randomSeed(),
                point.revenue(), point.lineStopHours(), point.avgInventoryValue(), point.recallVehicles(),
                point.profit()));
        if (!result.ok()) {
            context.error("KPI 전송", result);
        }
    }

    long inventoryValue(List<Stock> stock) {
        Map<String, Long> prices = measure.economics().unitPrices();
        long value = 0;
        for (Stock row : stock) {
            value += row.onHandQty() * prices.getOrDefault(row.itemCode(), 0L);
        }
        return value;
    }

    /** 품질 이슈가 새로 등록됐으면 리콜 대상을 다시 센다(FR-KPI-01d). */
    private void recount(SimContext context) {
        List<Issue> issues = world.issues();
        if (issues.size() == countedIssues) {
            return;
        }
        if (measure.mode() == Mode.PARTFLOW) {
            // LOT 추적으로 찾은 차만
            ApiResult<Long> recalls = context.api().recallCount();
            if (!recalls.ok()) {
                context.error("리콜 조회", recalls);
                return;
            }
            world.kpi().recall(recalls.body().intValue(), issues.size());
        } else {
            // LOT 기록이 없다고 가정: LOT 입고부터 이슈 등록까지 그 품목을 쓴 모든 차
            for (Issue issue : issues.subList(countedIssues, issues.size())) {
                LotInfo lot = world.lot(issue.lotNo());
                String itemCode = issue.itemCode() != null ? issue.itemCode()
                        : lot != null && lot.itemCode() != null ? lot.itemCode() : itemOf(issue.lotNo());
                LocalDateTime from = lot != null ? lot.receivedAt()
                        : properties.startTime().toLocalDate().atStartOfDay();
                ApiResult<TraceRange> range = context.api().vehiclesByItem(itemCode, from, issue.at());
                if (!range.ok()) {
                    context.error("기간 추적 " + itemCode, range);
                    return;
                }
                recallVins.addAll(range.body().vins());
            }
            world.kpi().recall(recallVins.size(), issues.size());
        }
        countedIssues = issues.size();
    }

    /** LOT 번호 "MTR-261204-001"의 앞부분으로 품목 코드 "P-MTR"을 만든다(품목을 모를 때만). */
    static String itemOf(String lotNo) {
        int dash = lotNo.indexOf('-');
        return "P-" + (dash < 0 ? lotNo : lotNo.substring(0, dash));
    }

    /** 실행이 끝나면 리포트를 저장한다(sim.report.dir이 있을 때만). */
    @Override
    public void finished(SimContext context) {
        Path file = reports.write(report(context.now()));
        if (file != null) {
            log.info("리포트 저장: {}", file.toAbsolutePath());
        }
    }

    public KpiReport report(LocalDateTime now) {
        String commit = measure.report() == null ? null : measure.report().commit();
        return new KpiReport(measure.label(), measure.mode().name(),
                measure.mode() == Mode.BASELINE ? measure.baseline().orderFactor() : null, properties.randomSeed(),
                properties.startTime(), now, LocalDate.now().toString(), commit == null || commit.isBlank() ? null
                        : commit, measure.economics(), world.kpi().current(now), List.copyOf(world.kpi().series()));
    }
}
