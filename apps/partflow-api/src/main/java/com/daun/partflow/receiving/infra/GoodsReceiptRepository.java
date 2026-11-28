package com.daun.partflow.receiving.infra;

import com.daun.partflow.receiving.domain.GoodsReceipt;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, Long> {

    Optional<GoodsReceipt> findByDeliveryId(Long deliveryId);

    /** 그 발주에서 이 입고까지(이 입고 포함) 합격한 수량의 합. 입고 당시의 발주 상태를 다시 구할 때 쓴다. */
    @Query("select coalesce(sum(g.passQty), 0) from GoodsReceipt g where g.poId = :poId and g.id <= :grId")
    long sumPassQtyUpTo(@Param("poId") Long poId, @Param("grId") Long grId);
}
