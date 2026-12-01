package com.daun.partflow.quality.api;

import com.daun.partflow.quality.infra.QualityMapper.IssueRow;
import java.time.LocalDateTime;
import java.util.List;

/**
 * affectedCount는 이 LOT이 들어간 차량 수 전체, affectedVins는 그 VIN 목록(최대 200개)이다.
 * 목록 조회에서는 affectedVins를 비운다.
 */
public record QualityIssueResponse(String issueNo, String lotNo, String itemCode, String supplierCode,
        String source, String description, String status, String disposition, LocalDateTime reportedAt,
        LocalDateTime closedAt, long affectedCount, List<String> affectedVins) {

    public static QualityIssueResponse of(IssueRow row, List<String> affectedVins) {
        return new QualityIssueResponse(row.issueNo(), row.lotNo(), row.itemCode(), row.supplierCode(), row.source(),
                row.description(), row.status(), row.disposition(), row.reportedAt(), row.closedAt(),
                row.affectedCount(), affectedVins);
    }
}
