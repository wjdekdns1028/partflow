package com.daun.partflow.mrp.infra;

import com.daun.partflow.mrp.infra.MrpRows.GrossRow;
import com.daun.partflow.mrp.infra.MrpRows.NettedRow;
import com.daun.partflow.mrp.infra.MrpRows.NettingInput;
import com.daun.partflow.mrp.infra.MrpRows.PlanDemand;
import com.daun.partflow.mrp.infra.MrpRows.ReleaseCandidate;
import com.daun.partflow.mrp.infra.MrpRows.ResultRow;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** MRP 집계 조회와 mrp_result 입출력. SQL은 resources/mapper/MrpMapper.xml. */
@Mapper
public interface MrpMapper {

    /** 상태 OPEN·IN_PROGRESS이고 납기가 horizonEnd 이전이며 남은 수량이 있는 계획(FR-MRP-02). */
    List<PlanDemand> findOpenPlans(@Param("horizonEnd") LocalDateTime horizonEnd);

    int insertGross(@Param("runId") Long runId, @Param("rows") List<GrossRow> rows);

    /** Step 2 입력을 LLC 오름차순으로 한 페이지 읽는다. */
    List<NettingInput> findNettingInputs(@Param("runId") Long runId, @Param("offset") int offset,
            @Param("limit") int limit);

    int updateNetted(NettedRow row);

    List<ReleaseCandidate> findReleaseCandidates(@Param("runId") Long runId);

    int countPlannedOrders(@Param("runId") Long runId);

    int deleteResults(@Param("runId") Long runId);

    List<ResultRow> findResults(@Param("runId") Long runId, @Param("offset") long offset, @Param("limit") int limit);

    long countResults(@Param("runId") Long runId);
}
