package com.daun.partflow.inventory.infra;

import com.daun.partflow.inventory.domain.Inventory;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inventory i where i.itemId = :itemId")
    Optional<Inventory> findByItemIdForUpdate(@Param("itemId") Long itemId);

    /** 여러 품목의 재고 행을 item_id 오름차순으로 한 번에 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inventory i where i.itemId in :itemIds order by i.itemId")
    List<Inventory> findAllByItemIdsForUpdate(@Param("itemIds") Collection<Long> itemIds);

    Optional<Inventory> findByItemId(Long itemId);

    @Query("select i from Inventory i where i.itemId in :itemIds order by i.itemId")
    List<Inventory> findAllByItemIds(@Param("itemIds") Collection<Long> itemIds);

    boolean existsByItemId(Long itemId);
}
