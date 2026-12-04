package com.daun.partflow.bom.infra;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** BOM 재귀 조회(MySQL WITH RECURSIVE). SQL은 resources/mapper/BomMapper.xml. */
@Mapper
public interface BomMapper {

    /**
     * 정전개: rootItemId 아래의 모든 하위 품목.
     *
     * @param specId 있으면 공통 행과 그 사양의 옵션 행만, null이면 모든 옵션 행
     * @param date   valid_from ≤ date &lt; valid_to 인 행만
     */
    List<ExplodeRow> explode(@Param("rootItemId") Long rootItemId, @Param("specId") Long specId,
            @Param("date") LocalDate date, @Param("maxDepth") int maxDepth);

    /**
     * 기준일과 사양에 맞는 BOM 행 전부(자식 품목 정보 포함). 메모리에서 트리를 만드는 전개 방식이 쓴다
     * (8.2의 비교 측정용: partflow.bom.explode-strategy=memory).
     */
    List<BomEdgeRow> findApplicableEdges(@Param("specId") Long specId, @Param("date") LocalDate date);

    /** 역전개: itemId를 쓰는 상위 품목을 최상위까지. 경로마다 한 행. */
    List<WhereUsedRow> whereUsed(@Param("itemId") Long itemId, @Param("date") LocalDate date,
            @Param("maxDepth") int maxDepth);
}
