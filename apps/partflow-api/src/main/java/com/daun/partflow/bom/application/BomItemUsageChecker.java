package com.daun.partflow.bom.application;

import com.daun.partflow.bom.infra.BomRepository;
import com.daun.partflow.master.domain.ItemUsageChecker;
import org.springframework.stereotype.Component;

/** master의 ItemUsageChecker를 bom이 구현한다(의존 방향: bom → master). */
@Component
public class BomItemUsageChecker implements ItemUsageChecker {

    private final BomRepository bomRepository;

    public BomItemUsageChecker(BomRepository bomRepository) {
        this.bomRepository = bomRepository;
    }

    @Override
    public boolean isUsedInBom(Long itemId) {
        return bomRepository.existsByParentItemIdOrChildItemId(itemId, itemId);
    }
}
