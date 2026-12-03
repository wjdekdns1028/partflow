package com.daun.partflow.world.api;

import java.util.List;

import com.daun.partflow.world.infra.WorldMapper.LotRow;
import com.daun.partflow.world.infra.WorldMapper.NoticeRow;

/** GET /api/world/suppliers/{code} (요구사항 6.3, 6.7). 협력사를 눌렀을 때의 패널. */
public record SupplierPanelResponse(String code, String name, String status, long deliveryCount, long lateCount,
        List<LotRow> recentLots, List<NoticeRow> notices) {
}
