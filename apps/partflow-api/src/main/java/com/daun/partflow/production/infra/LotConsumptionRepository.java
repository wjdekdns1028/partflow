package com.daun.partflow.production.infra;

import com.daun.partflow.production.domain.LotConsumption;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LotConsumptionRepository extends JpaRepository<LotConsumption, Long> {
}
