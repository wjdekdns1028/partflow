package com.daun.partflow.quality.infra;

import com.daun.partflow.quality.domain.QualityIssue;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QualityIssueRepository extends JpaRepository<QualityIssue, Long> {

    /** 이슈 번호로 id와 LOT id만 읽는다(엔티티를 올리지 않아, 뒤의 잠금 조회가 최신 값을 읽는다). */
    @Query("select q.id as issueId, q.lotId as lotId from QualityIssue q where q.issueNo = :issueNo")
    Optional<IssueRef> findRefByIssueNo(@Param("issueNo") String issueNo);

    interface IssueRef {
        Long getIssueId();

        Long getLotId();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from QualityIssue q where q.id = :id")
    Optional<QualityIssue> findByIdForUpdate(@Param("id") Long id);

    /**
     * 그 LOT의 열린 이슈를 잠그며 읽는다. 잠금 조회라 다른 요청이 방금 커밋한 이슈도 보인다
     * (일반 조회는 트랜잭션이 시작할 때의 모습만 본다).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select q from QualityIssue q
            where q.lotId = :lotId and q.status = com.daun.partflow.quality.domain.IssueStatus.OPEN
            """)
    List<QualityIssue> findOpenByLotIdForUpdate(@Param("lotId") Long lotId);

    boolean existsByLotId(Long lotId);
}
