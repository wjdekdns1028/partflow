package com.daun.partflow.quality.api;

import com.daun.partflow.quality.infra.ClaimMapper.SuspectRow;
import java.time.LocalDateTime;

public record SuspectResponse(String lotNo, String itemCode, String supplierCode, long claimCount,
        LocalDateTime lastClaimedAt) {

    public static SuspectResponse of(SuspectRow row) {
        return new SuspectResponse(row.lotNo(), row.itemCode(), row.supplierCode(), row.claimCount(),
                row.lastClaimedAt());
    }
}
