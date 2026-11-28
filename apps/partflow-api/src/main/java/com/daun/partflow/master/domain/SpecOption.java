package com.daun.partflow.master.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

/** 사양에 포함된 옵션 코드. PK는 (spec_id, option_code). */
@Entity
@Table(name = "spec_option")
@IdClass(SpecOption.Key.class)
public class SpecOption {

    @Id
    @Column(name = "spec_id", nullable = false)
    private Long specId;

    @Id
    @Column(name = "option_code", nullable = false, length = 20)
    private String optionCode;

    protected SpecOption() {
    }

    public Long getSpecId() {
        return specId;
    }

    public String getOptionCode() {
        return optionCode;
    }

    public static class Key implements Serializable {
        private Long specId;
        private String optionCode;

        public Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other && Objects.equals(specId, other.specId)
                    && Objects.equals(optionCode, other.optionCode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(specId, optionCode);
        }
    }
}
