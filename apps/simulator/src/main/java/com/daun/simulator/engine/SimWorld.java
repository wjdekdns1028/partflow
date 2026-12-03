package com.daun.simulator.engine;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.daun.simulator.config.SimProperties;

/** 시뮬레이터가 기억하는 세계의 상태. 초기화하면 전부 지운다. 엔진의 잠금 안에서만 읽고 쓴다. */
@Component
public class SimWorld {

    /** 협력사 한 곳의 상태. */
    public static class SupplierState {

        private final String code;
        private final SimProperties.Supplier profile;
        private LocalDateTime haltedUntil;
        private boolean hiddenDefectPending;
        private String lastLotNo;
        private int deliverySeq;
        private final Set<String> shipping = new HashSet<>();

        SupplierState(String code, SimProperties.Supplier profile) {
            this.code = code;
            this.profile = profile;
        }

        public String code() {
            return code;
        }

        public SimProperties.Supplier profile() {
            return profile;
        }

        /** 공급 중단이 끝나는 시각. 중단 중이 아니면 null. */
        public LocalDateTime haltedUntil() {
            return haltedUntil;
        }

        public void haltUntil(LocalDateTime until) {
            this.haltedUntil = until;
        }

        public boolean haltedAt(LocalDateTime at) {
            return haltedUntil != null && at.isBefore(haltedUntil);
        }

        /** 다음 납품 LOT을 몰래 불량으로 표시하기로 했는지(HIDDEN_DEFECT). */
        public boolean hiddenDefectPending() {
            return hiddenDefectPending;
        }

        public void hiddenDefectPending(boolean pending) {
            this.hiddenDefectPending = pending;
        }

        public String lastLotNo() {
            return lastLotNo;
        }

        public void lastLotNo(String lotNo) {
            this.lastLotNo = lotNo;
        }

        /** 출하를 준비 중이거나 운송 중인 발주 번호. 같은 발주에 납품을 두 번 잡지 않으려고 둔다. */
        public Set<String> shipping() {
            return shipping;
        }

        /** 납품 번호. 협력사가 부여하고 부품다있소에서 멱등키로 쓴다. */
        public String nextDeliveryNo() {
            return "DLV-%s-%04d".formatted(code, ++deliverySeq);
        }
    }

    /** 운송 중인 납품. eta는 물류 지연으로 늦춰질 수 있다. failQty는 검사 때 한 번 정한다. */
    public static class Transit {

        private final String deliveryNo;
        private final String supplierCode;
        private final String poNo;
        private final int qty;
        private LocalDateTime eta;
        private Integer failQty;

        public Transit(String deliveryNo, String supplierCode, String poNo, int qty, LocalDateTime eta) {
            this.deliveryNo = deliveryNo;
            this.supplierCode = supplierCode;
            this.poNo = poNo;
            this.qty = qty;
            this.eta = eta;
        }

        public String deliveryNo() {
            return deliveryNo;
        }

        public String supplierCode() {
            return supplierCode;
        }

        public String poNo() {
            return poNo;
        }

        public int qty() {
            return qty;
        }

        public LocalDateTime eta() {
            return eta;
        }

        public void eta(LocalDateTime eta) {
            this.eta = eta;
        }

        public Integer failQty() {
            return failQty;
        }

        public void failQty(int failQty) {
            this.failQty = failQty;
        }
    }

    /** 흐름에서 눈여겨볼 순간(라인 정지, 숨은 불량 LOT 입고, 클레임, 이슈 등록 등). 테스트와 로그가 본다. */
    public record Mark(LocalDateTime at, String type, String detail) {
    }

    private final SimProperties properties;
    private final Map<String, SupplierState> suppliers = new LinkedHashMap<>();
    private final Map<String, Transit> inTransit = new LinkedHashMap<>();
    private final Set<String> defectLots = new HashSet<>();
    private final List<Mark> marks = new ArrayList<>();

    public SimWorld(SimProperties properties) {
        this.properties = properties;
        clear();
    }

    public Map<String, SupplierState> suppliers() {
        return suppliers;
    }

    public SupplierState supplier(String code) {
        return suppliers.get(code);
    }

    /** 운송 중인 납품(납품 번호 → 납품). 출하한 순서를 유지한다. */
    public Map<String, Transit> inTransit() {
        return inTransit;
    }

    /** 그 협력사의 운송 중인 납품 수. */
    public int inTransitOf(String supplierCode) {
        return (int) inTransit.values().stream().filter(t -> t.supplierCode().equals(supplierCode)).count();
    }

    /** 몰래 불량으로 표시한 LOT 번호(HIDDEN_DEFECT). 부품다있소는 모른다. */
    public Set<String> defectLots() {
        return defectLots;
    }

    public void mark(LocalDateTime at, String type, String detail) {
        marks.add(new Mark(at, type, detail));
    }

    public List<Mark> marks() {
        return marks;
    }

    /** 그 종류의 첫 순간. 없으면 null. */
    public Mark firstMark(String type) {
        return marks.stream().filter(m -> m.type().equals(type)).findFirst().orElse(null);
    }

    public void clear() {
        inTransit.clear();
        defectLots.clear();
        marks.clear();
        suppliers.clear();
        properties.suppliers().forEach((code, profile) -> suppliers.put(code, new SupplierState(code, profile)));
    }
}
