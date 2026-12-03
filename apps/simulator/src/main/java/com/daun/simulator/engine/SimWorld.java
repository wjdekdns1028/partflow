package com.daun.simulator.engine;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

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

        /** 납품 번호. 협력사가 부여하고 부품다있소에서 멱등키로 쓴다. */
        public String nextDeliveryNo() {
            return "DLV-%s-%04d".formatted(code, ++deliverySeq);
        }
    }

    private final SimProperties properties;
    private final Map<String, SupplierState> suppliers = new LinkedHashMap<>();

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

    /** 그 협력사의 운송 중인 납품 수. */
    public int inTransitOf(String supplierCode) {
        return 0;
    }

    public void clear() {
        suppliers.clear();
        properties.suppliers().forEach((code, profile) -> suppliers.put(code, new SupplierState(code, profile)));
    }
}
