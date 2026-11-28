package com.daun.partflow.master.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 사양. 완성차(FG) 하나에 옵션 묶음을 정한다(예: DA1-PRM = LEATHER). */
@Entity
@Table(name = "spec")
public class Spec {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "spec_code", nullable = false, unique = true, length = 30)
    private String specCode;

    @Column(name = "fg_item_id", nullable = false)
    private Long fgItemId;

    @Column(nullable = false, length = 50)
    private String name;

    protected Spec() {
    }

    public Long getId() {
        return id;
    }

    public String getSpecCode() {
        return specCode;
    }

    public Long getFgItemId() {
        return fgItemId;
    }

    public String getName() {
        return name;
    }
}
