package com.daun.partflow.inventory.infra;

import com.daun.partflow.inventory.domain.Lot;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LotRepository extends JpaRepository<Lot, Long> {

    /** 생산에 쓸 수 있는 LOT을 선입선출 순서(입고 시각, id)로 잠그며 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select l from Lot l
            where l.itemId = :itemId and l.status = com.daun.partflow.inventory.domain.LotStatus.AVAILABLE
            order by l.receivedAt, l.id
            """)
    List<Lot> findAvailableForUpdate(@Param("itemId") Long itemId);

    /** 여러 품목의 쓸 수 있는 LOT을 품목, 선입선출 순서로 한 번에 잠그며 읽는다(차 생산). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select l from Lot l
            where l.itemId in :itemIds and l.status = com.daun.partflow.inventory.domain.LotStatus.AVAILABLE
            order by l.itemId, l.receivedAt, l.id
            """)
    List<Lot> findAvailableForUpdate(@Param("itemIds") Collection<Long> itemIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Lot l where l.id = :id")
    Optional<Lot> findByIdForUpdate(@Param("id") Long id);

    /** LOT 번호로 id와 품목 id만 읽는다(엔티티를 올리지 않아, 뒤의 잠금 조회가 최신 값을 읽는다). */
    @Query("select l.id as lotId, l.itemId as itemId from Lot l where l.lotNo = :lotNo")
    Optional<LotRef> findRefByLotNo(@Param("lotNo") String lotNo);

    @Query("select l.id as lotId, l.itemId as itemId from Lot l where l.id = :id")
    Optional<LotRef> findRefById(@Param("id") Long id);

    interface LotRef {
        Long getLotId();

        Long getItemId();
    }
}
