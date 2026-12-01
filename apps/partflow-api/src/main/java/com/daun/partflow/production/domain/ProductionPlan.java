package com.daun.partflow.production.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 생산계획: 어떤 사양의 차를 몇 대, 언제까지 만들지. 딜러 주문에서 만들어진다. */
@Entity
@Table(name = "production_plan")
@EntityListeners(AuditingEntityListener.class)
public class ProductionPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_no", nullable = false, unique = true, length = 30)
    private String planNo;

    @Column(name = "spec_id", nullable = false)
    private Long specId;

    @Column(nullable = false)
    private int qty;

    @Column(name = "produced_qty", nullable = false)
    private int producedQty;

    @Column(name = "due_at", nullable = false)
    private LocalDateTime dueAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private PlanStatus status;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected ProductionPlan() {
    }

    public static ProductionPlan create(String planNo, Long specId, int qty, LocalDateTime dueAt) {
        ProductionPlan plan = new ProductionPlan();
        plan.planNo = planNo;
        plan.specId = specId;
        plan.qty = qty;
        plan.producedQty = 0;
        plan.dueAt = dueAt;
        plan.status = PlanStatus.OPEN;
        return plan;
    }

    /** 차 한 대를 만들었다. 다 채우면 DONE, 아니면 IN_PROGRESS. */
    public void produceOne() {
        if (status != PlanStatus.OPEN && status != PlanStatus.IN_PROGRESS) {
            throw new IllegalStateException("계획 " + planNo + "은(는) " + status + " 상태라 생산할 수 없습니다");
        }
        producedQty += 1;
        status = producedQty >= qty ? PlanStatus.DONE : PlanStatus.IN_PROGRESS;
    }

    /** 아직 만들지 않은 대수. MRP의 소요 계산에 쓴다. */
    public int remainingQty() {
        return qty - producedQty;
    }

    public Long getId() {
        return id;
    }

    public String getPlanNo() {
        return planNo;
    }

    public Long getSpecId() {
        return specId;
    }

    public int getQty() {
        return qty;
    }

    public int getProducedQty() {
        return producedQty;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public PlanStatus getStatus() {
        return status;
    }
}
