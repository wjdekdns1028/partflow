package com.daun.partflow.bom.application;

import com.daun.partflow.bom.api.BomCreateRequest;
import com.daun.partflow.bom.api.BomResponse;
import com.daun.partflow.bom.api.BomUpdateRequest;
import com.daun.partflow.bom.domain.Bom;
import com.daun.partflow.bom.domain.BomCycleChecker;
import com.daun.partflow.bom.domain.LlcCalculator;
import com.daun.partflow.bom.infra.BomRepository;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.infra.ItemRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** BOM 등록·수정·삭제(FR-BOM-02·03)와 LLC 재계산(FR-BOM-07). */
@Service
public class BomService {

    private final BomRepository bomRepository;
    private final ItemRepository itemRepository;

    public BomService(BomRepository bomRepository, ItemRepository itemRepository) {
        this.bomRepository = bomRepository;
        this.itemRepository = itemRepository;
    }

    @Transactional
    public BomResponse create(BomCreateRequest request) {
        Item parent = findItem(request.parentItemCode());
        Item child = findItem(request.childItemCode());
        requireActive(parent);
        requireActive(child);
        String optionCode = blankToNull(request.optionCode());
        Bom bom = Bom.create(parent.getId(), child.getId(), request.qtyPer(), optionCode,
                request.validFrom(), request.validTo());
        validatePeriod(bom.getValidFrom(), bom.getValidTo());

        // 1) 순환·깊이: 유효기간·옵션과 관계없이 모든 연결을 놓고 본다.
        BomCycleChecker.check(bomRepository.findAllEdges(), parent.getId(), child.getId());
        // 2) 같은 부모·자식·옵션의 기간 겹침
        validateNoOverlap(bom, null);

        bomRepository.saveAndFlush(bom);
        recalculateLowLevelCodes();
        return BomResponse.of(bom, parent.getItemCode(), child.getItemCode());
    }

    @Transactional
    public BomResponse update(Long id, BomUpdateRequest request) {
        Bom bom = findBom(id);
        LocalDate validTo = request.validTo() == null ? Bom.OPEN_END : request.validTo();
        validatePeriod(bom.getValidFrom(), validTo);
        Bom changed = Bom.create(bom.getParentItemId(), bom.getChildItemId(), request.qtyPer(),
                bom.getOptionCode(), bom.getValidFrom(), validTo);
        validateNoOverlap(changed, id);

        bom.change(request.qtyPer(), validTo);
        bomRepository.flush();
        recalculateLowLevelCodes();
        return BomResponse.of(bom, itemCode(bom.getParentItemId()), itemCode(bom.getChildItemId()));
    }

    @Transactional
    public void delete(Long id) {
        bomRepository.delete(findBom(id));
        bomRepository.flush();
        recalculateLowLevelCodes();
    }

    /** BOM이 바뀐 것과 같은 트랜잭션에서 전체 LLC를 다시 계산한다. 바뀐 품목만 갱신된다. */
    @Transactional
    public void recalculateLowLevelCodes() {
        List<Item> items = itemRepository.findAll();
        Map<Long, Integer> llc = LlcCalculator.calculate(
                items.stream().map(Item::getId).toList(), bomRepository.findAllEdges());
        for (Item item : items) {
            int calculated = llc.getOrDefault(item.getId(), 0);
            if (item.getLowLevelCode() != calculated) {
                item.changeLowLevelCode(calculated);
            }
        }
        itemRepository.flush();
    }

    /** 비활성 품목은 부모로도 자식으로도 등록할 수 없다(FR-BOM-02). */
    private void requireActive(Item item) {
        if (!item.isActive()) {
            throw new BusinessException(ErrorCode.ITEM_INACTIVE, ErrorCode.ITEM_INACTIVE.defaultMessage(),
                    Map.of("itemCode", item.getItemCode()));
        }
    }

    private void validatePeriod(LocalDate validFrom, LocalDate validTo) {
        if (!validFrom.isBefore(validTo)) {
            throw BusinessException.invalidField("validTo", "종료일은 시작일보다 뒤여야 합니다");
        }
    }

    private void validateNoOverlap(Bom candidate, Long ignoreId) {
        boolean overlapped = bomRepository
                .findByParentItemIdAndChildItemId(candidate.getParentItemId(), candidate.getChildItemId()).stream()
                .filter(existing -> !existing.getId().equals(ignoreId))
                .anyMatch(existing -> existing.overlaps(candidate.getOptionCode(), candidate.getValidFrom(),
                        candidate.getValidTo()));
        if (overlapped) {
            throw new BusinessException(ErrorCode.BOM_OVERLAP);
        }
    }

    private Item findItem(String itemCode) {
        return itemRepository.findByItemCode(itemCode)
                .orElseThrow(() -> BusinessException.notFound("품목", itemCode));
    }

    private Bom findBom(Long id) {
        return bomRepository.findById(id).orElseThrow(() -> BusinessException.notFound("BOM", String.valueOf(id)));
    }

    private String itemCode(Long itemId) {
        return itemRepository.findById(itemId).map(Item::getItemCode).orElse(null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
