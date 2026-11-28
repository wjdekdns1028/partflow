package com.daun.partflow.bom.api;

import com.daun.partflow.bom.domain.Bom;
import java.time.LocalDate;

public record BomResponse(Long id, String parentItemCode, String childItemCode, int qtyPer, String optionCode,
        LocalDate validFrom, LocalDate validTo) {

    public static BomResponse of(Bom bom, String parentItemCode, String childItemCode) {
        return new BomResponse(bom.getId(), parentItemCode, childItemCode, bom.getQtyPer(), bom.getOptionCode(),
                bom.getValidFrom(), bom.getValidTo());
    }
}
