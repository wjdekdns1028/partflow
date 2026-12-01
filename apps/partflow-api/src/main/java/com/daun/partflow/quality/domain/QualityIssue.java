package com.daun.partflow.quality.domain;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 품질 이슈: 특정 LOT에 불량이 있다는 기록. 열려 있는 동안 그 LOT은 격리된다. */
@Entity
@Table(name = "quality_issue")
public class QualityIssue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "issue_no", nullable = false, unique = true, length = 30)
    private String issueNo;

    @Column(name = "lot_id", nullable = false)
    private Long lotId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private IssueSource source;

    @Column(nullable = false, length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private IssueStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    private Disposition disposition;

    @Column(name = "reported_at", nullable = false)
    private LocalDateTime reportedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    protected QualityIssue() {
    }

    public static QualityIssue open(String issueNo, Long lotId, IssueSource source, String description,
            LocalDateTime reportedAt) {
        QualityIssue issue = new QualityIssue();
        issue.issueNo = issueNo;
        issue.lotId = lotId;
        issue.source = source;
        issue.description = description;
        issue.status = IssueStatus.OPEN;
        issue.reportedAt = reportedAt;
        return issue;
    }

    /** OPEN → CLOSED. 이미 닫힌 이슈면 409 INVALID_STATE. */
    public void close(Disposition disposition, LocalDateTime closedAt) {
        if (status != IssueStatus.OPEN) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "품질 이슈 " + issueNo + "은(는) 이미 닫혀 있습니다");
        }
        this.status = IssueStatus.CLOSED;
        this.disposition = disposition;
        this.closedAt = closedAt;
    }

    public Long getId() {
        return id;
    }

    public String getIssueNo() {
        return issueNo;
    }

    public Long getLotId() {
        return lotId;
    }

    public IssueSource getSource() {
        return source;
    }

    public String getDescription() {
        return description;
    }

    public IssueStatus getStatus() {
        return status;
    }

    public Disposition getDisposition() {
        return disposition;
    }

    public LocalDateTime getReportedAt() {
        return reportedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }
}
