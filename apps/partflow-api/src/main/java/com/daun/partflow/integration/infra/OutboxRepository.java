package com.daun.partflow.integration.infra;

import com.daun.partflow.integration.domain.InterfaceOutbox;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<InterfaceOutbox, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from InterfaceOutbox o where o.id = :id")
    Optional<InterfaceOutbox> findByIdForUpdate(@Param("id") Long id);
}
