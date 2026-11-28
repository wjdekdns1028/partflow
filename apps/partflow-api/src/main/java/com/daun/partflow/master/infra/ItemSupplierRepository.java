package com.daun.partflow.master.infra;

import com.daun.partflow.master.domain.ItemSupplier;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemSupplierRepository extends JpaRepository<ItemSupplier, Long> {

    List<ItemSupplier> findByItemIdOrderByPriority(Long itemId);

    Optional<ItemSupplier> findByItemIdAndSupplierId(Long itemId, Long supplierId);
}
