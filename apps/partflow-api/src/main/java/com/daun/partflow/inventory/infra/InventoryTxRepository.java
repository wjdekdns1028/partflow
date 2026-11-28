package com.daun.partflow.inventory.infra;

import com.daun.partflow.inventory.domain.InventoryTx;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryTxRepository extends JpaRepository<InventoryTx, Long> {
}
