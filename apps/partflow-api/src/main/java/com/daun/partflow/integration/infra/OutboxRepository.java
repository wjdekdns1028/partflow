package com.daun.partflow.integration.infra;

import com.daun.partflow.integration.domain.InterfaceOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxRepository extends JpaRepository<InterfaceOutbox, Long> {
}
