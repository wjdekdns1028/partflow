package com.daun.partflow.quality.infra;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 정비 클레임과 의심 LOT 조회. SQL은 resources/mapper/ClaimMapper.xml. */
@Mapper
public interface ClaimMapper {

    /** 그 차에 그 품목으로 들어간 LOT 하나와 투입 수량. */
    record UsedLot(Long lotId, String lotNo, String supplierCode, int qty) {
    }

    record SuspectRow(String lotNo, String itemCode, String supplierCode, long claimCount,
            LocalDateTime lastClaimedAt) {
    }

    /** 투입 수량이 많은 순, 같으면 먼저 입고된 순. 첫 행이 클레임에 기록할 기본 LOT이다. */
    List<UsedLot> findUsedLots(@Param("vehicleId") Long vehicleId, @Param("itemId") Long itemId);

    long countClaimsSince(@Param("lotId") Long lotId, @Param("since") LocalDateTime since);

    /** since 이후 클레임이 minClaims건 이상이고 품질 이슈 이력이 없는 LOT. */
    List<SuspectRow> findSuspects(@Param("since") LocalDateTime since, @Param("minClaims") int minClaims);
}
