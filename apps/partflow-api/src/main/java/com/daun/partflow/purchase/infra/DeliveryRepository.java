package com.daun.partflow.purchase.infra;

import com.daun.partflow.purchase.domain.Delivery;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByDeliveryNo(String deliveryNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Delivery d where d.deliveryNo = :deliveryNo")
    Optional<Delivery> findByDeliveryNoForUpdate(@Param("deliveryNo") String deliveryNo);

    /** 그 발주에서 아직 도착하지 않은(IN_TRANSIT) 납품 수량 합. */
    @Query("""
            select coalesce(sum(d.qty), 0) from Delivery d
            where d.poId = :poId and d.status = com.daun.partflow.purchase.domain.DeliveryStatus.IN_TRANSIT
            """)
    long sumInTransitQty(@Param("poId") Long poId);
}
