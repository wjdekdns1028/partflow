package com.daun.partflow.production.infra;

import com.daun.partflow.production.domain.PlanStatus;
import com.daun.partflow.production.domain.ProductionPlan;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ProductionPlanRepository extends JpaRepository<ProductionPlan, Long> {

    Page<ProductionPlan> findByStatus(PlanStatus status, Pageable pageable);

    /**
     * 열린 계획(OPEN·IN_PROGRESS)의 사양 id만 읽는다. 엔티티를 올리지 않는다:
     * 미리 올려 두면 뒤의 잠금 조회가 최신 값 대신 이미 올라온 옛 상태를 돌려주기 때문이다.
     */
    @Query("""
            select distinct p.specId from ProductionPlan p
            where p.status in (com.daun.partflow.production.domain.PlanStatus.OPEN,
                               com.daun.partflow.production.domain.PlanStatus.IN_PROGRESS)
            """)
    List<Long> findOpenSpecIds();

    /** 열린 계획을 납기 순으로 잠그며 읽는다(최신 값). 생산은 재고 행을 잠근 뒤에 이것을 부른다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from ProductionPlan p
            where p.status in (com.daun.partflow.production.domain.PlanStatus.OPEN,
                               com.daun.partflow.production.domain.PlanStatus.IN_PROGRESS)
            order by p.dueAt, p.id
            """)
    List<ProductionPlan> findOpenForUpdate();
}
