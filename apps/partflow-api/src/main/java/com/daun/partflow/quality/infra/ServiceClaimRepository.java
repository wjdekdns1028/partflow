package com.daun.partflow.quality.infra;

import com.daun.partflow.quality.domain.ServiceClaim;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServiceClaimRepository extends JpaRepository<ServiceClaim, Long> {
}
