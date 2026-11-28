package com.daun.partflow.inventory.infra;

import com.daun.partflow.inventory.domain.Lot;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LotRepository extends JpaRepository<Lot, Long> {
}
