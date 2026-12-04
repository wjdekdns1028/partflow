package com.daun.partflow.inventory.infra;

import com.daun.partflow.inventory.domain.Inventory;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inventory i where i.itemId = :itemId")
    Optional<Inventory> findByItemIdForUpdate(@Param("itemId") Long itemId);

    Optional<Inventory> findByItemId(Long itemId);

    boolean existsByItemId(Long itemId);
}
