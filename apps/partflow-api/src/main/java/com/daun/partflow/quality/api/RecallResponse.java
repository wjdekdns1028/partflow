package com.daun.partflow.quality.api;

import com.daun.partflow.quality.infra.QualityMapper.RecallRow;
import java.time.LocalDateTime;
import java.util.List;

/** 리콜 대상 차량 한 대와, 원인이 된 LOT·이슈 번호. */
public record RecallResponse(String vin, String specCode, LocalDateTime producedAt, List<String> lotNos,
        List<String> issueNos) {

    public static RecallResponse of(RecallRow row) {
        return new RecallResponse(row.vin(), row.specCode(), row.producedAt(),
                List.of(row.lotNos().split(",")), List.of(row.issueNos().split(",")));
    }
}
