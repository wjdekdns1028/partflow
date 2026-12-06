package com.daun.partflow.production.infra;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 생산 기록의 묶음 저장. SQL은 resources/mapper/ProductionMapper.xml. */
@Mapper
public interface ProductionMapper {

    /** 차 한 대에 LOT 하나가 몇 개 들어갔는지. */
    record ConsumptionRow(Long lotId, Long itemId, int qty) {
    }

    /**
     * 차 한 대의 lot_consumption을 한 문장으로 남긴다. 엔티티로 한 줄씩 저장하면 줄마다 DB를 왕복해
     * 재고 잠금을 쥔 시간이 길어진다(요구사항 8.2).
     */
    int insertConsumptions(@Param("vehicleId") Long vehicleId, @Param("rows") List<ConsumptionRow> rows);
}
