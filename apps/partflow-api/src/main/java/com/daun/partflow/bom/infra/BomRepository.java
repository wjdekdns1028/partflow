package com.daun.partflow.bom.infra;

import com.daun.partflow.bom.domain.Bom;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BomRepository extends JpaRepository<Bom, Long> {

    boolean existsByParentItemIdOrChildItemId(Long parentItemId, Long childItemId);
}
