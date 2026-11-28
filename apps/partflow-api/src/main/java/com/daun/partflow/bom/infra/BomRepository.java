package com.daun.partflow.bom.infra;

import com.daun.partflow.bom.domain.Bom;
import com.daun.partflow.bom.domain.BomEdge;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BomRepository extends JpaRepository<Bom, Long> {

    boolean existsByParentItemIdOrChildItemId(Long parentItemId, Long childItemId);

    List<Bom> findByParentItemIdAndChildItemId(Long parentItemId, Long childItemId);

    /** 유효기간·옵션과 관계없이 모든 부모 → 자식 연결(순환 검사와 LLC 계산용). */
    @Query("select distinct new com.daun.partflow.bom.domain.BomEdge(b.parentItemId, b.childItemId) from Bom b")
    List<BomEdge> findAllEdges();
}
