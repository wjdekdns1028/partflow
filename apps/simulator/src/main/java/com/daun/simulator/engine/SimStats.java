package com.daun.simulator.engine;

import java.util.LinkedHashMap;
import java.util.Map;

/** 누적 수치. /sim/state로 내보내고 테스트가 결과를 확인하는 데 쓴다. 엔진의 잠금 안에서만 바꾼다. */
public class SimStats {

    public static final String ERRORS = "errorCount";
    public static final String STEPS = "steps";
    public static final String PLANS = "plansCreated";
    public static final String PLANNED_VEHICLES = "vehiclesOrdered";
    public static final String ACKS = "ordersAcked";
    public static final String DELIVERIES = "deliveriesShipped";
    public static final String RECEIPTS = "goodsReceipts";
    public static final String PRODUCED = "vehiclesProduced";
    public static final String LINE_STOPS = "lineStops";
    public static final String LINE_RESUMES = "lineResumes";
    public static final String CLAIMS = "claims";
    public static final String ISSUES = "issuesRegistered";
    public static final String HALTS = "supplierHalts";
    public static final String LOGISTICS_DELAYS = "logisticsDelays";
    public static final String HIDDEN_DEFECTS = "hiddenDefects";

    private final Map<String, Long> counters = new LinkedHashMap<>();

    public SimStats() {
        clear();
    }

    public void inc(String name) {
        add(name, 1);
    }

    public void add(String name, long amount) {
        counters.merge(name, amount, Long::sum);
    }

    public long get(String name) {
        return counters.getOrDefault(name, 0L);
    }

    public Map<String, Long> snapshot() {
        return new LinkedHashMap<>(counters);
    }

    public void clear() {
        counters.clear();
        for (String name : new String[] {ERRORS, STEPS, PLANS, PLANNED_VEHICLES, ACKS, DELIVERIES, RECEIPTS, PRODUCED,
                LINE_STOPS, LINE_RESUMES, CLAIMS, ISSUES, HALTS, LOGISTICS_DELAYS, HIDDEN_DEFECTS}) {
            counters.put(name, 0L);
        }
    }
}
