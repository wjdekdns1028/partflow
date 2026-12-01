package com.daun.partflow.quality.api;

import java.time.LocalDateTime;

/**
 * lotNo는 클레임에 기록된 LOT(특정하지 못했으면 null)이다.
 * recentClaimCount는 그 LOT의 최근 168시간 클레임 수, suspect는 이번 클레임으로 의심 이벤트가 나갔는지다.
 */
public record ServiceClaimResponse(Long claimId, String vin, String itemCode, String lotNo, String symptom,
        LocalDateTime claimedAt, long recentClaimCount, boolean suspect) {
}
