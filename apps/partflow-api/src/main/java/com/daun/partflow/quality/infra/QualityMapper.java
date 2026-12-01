package com.daun.partflow.quality.infra;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 품질 이슈·리콜 조회. SQL은 resources/mapper/QualityMapper.xml. */
@Mapper
public interface QualityMapper {

    record IssueRow(String issueNo, String lotNo, String itemCode, String supplierCode, String source,
            String description, String status, String disposition, LocalDateTime reportedAt,
            LocalDateTime closedAt, long affectedCount) {
    }

    /** lotNos·issueNos는 쉼표로 이은 문자열이다. */
    record RecallRow(String vin, String specCode, LocalDateTime producedAt, String lotNos, String issueNos) {
    }

    IssueRow findIssue(@Param("issueNo") String issueNo);

    List<IssueRow> findIssues(@Param("status") String status, @Param("offset") long offset,
            @Param("limit") int limit);

    long countIssues(@Param("status") String status);

    List<RecallRow> findRecalls(@Param("offset") long offset, @Param("limit") int limit);

    long countRecalls();
}
