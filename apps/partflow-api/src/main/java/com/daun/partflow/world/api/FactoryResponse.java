package com.daun.partflow.world.api;

import java.time.LocalDateTime;
import java.util.List;

import com.daun.partflow.world.infra.WorldMapper.OpenOrderRow;

/** GET /api/world/factory (요구사항 6.3, 6.7). 공장을 눌렀을 때의 패널. */
public record FactoryResponse(Line line, List<Item> items, List<OpenOrderRow> openOrders) {

    public record Line(String status, String reason, LocalDateTime changedAt) {
    }

    /** vehiclesCovered = 현재고 ÷ 이 품목을 쓰는 사양 중 가장 큰 대당 소요량. 쓰는 사양이 없으면 null. */
    public record Item(String itemCode, String name, int onHandQty, Integer vehiclesCovered) {
    }
}
