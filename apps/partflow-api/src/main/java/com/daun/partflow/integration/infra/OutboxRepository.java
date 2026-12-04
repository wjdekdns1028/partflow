package com.daun.partflow.integration.infra;

import com.daun.partflow.integration.domain.InterfaceOutbox;
import com.daun.partflow.integration.domain.OutboxEventType;
import com.daun.partflow.integration.domain.OutboxStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<InterfaceOutbox, Long> {

    Page<InterfaceOutbox> findByStatus(OutboxStatus status, Pageable pageable);

    long countByStatusIn(List<OutboxStatus> statuses);

    /** 유형·상태별 건수(요약용). */
    @Query("select o.eventType as eventType, o.status as status, count(o) as count from InterfaceOutbox o "
            + "group by o.eventType, o.status")
    List<TypeStatusCount> countByTypeAndStatus();

    interface TypeStatusCount {
        OutboxEventType getEventType();

        OutboxStatus getStatus();

        long getCount();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from InterfaceOutbox o where o.id = :id")
    Optional<InterfaceOutbox> findByIdForUpdate(@Param("id") Long id);
}
