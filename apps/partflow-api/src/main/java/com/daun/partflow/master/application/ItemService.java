package com.daun.partflow.master.application;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.master.api.ItemCreateRequest;
import com.daun.partflow.master.api.ItemResponse;
import com.daun.partflow.master.api.ItemUpdateRequest;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.domain.ItemRegisteredEvent;
import com.daun.partflow.master.domain.ItemUsageChecker;
import com.daun.partflow.master.domain.Supplier;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.master.infra.SupplierRepository;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 품목 등록·수정·비활성화(FR-BOM-01). */
@Service
@Transactional(readOnly = true)
public class ItemService {

    private final ItemRepository itemRepository;
    private final SupplierRepository supplierRepository;
    private final ItemUsageChecker itemUsageChecker;
    private final ApplicationEventPublisher events;

    public ItemService(ItemRepository itemRepository, SupplierRepository supplierRepository,
            ItemUsageChecker itemUsageChecker, ApplicationEventPublisher events) {
        this.itemRepository = itemRepository;
        this.supplierRepository = supplierRepository;
        this.itemUsageChecker = itemUsageChecker;
        this.events = events;
    }

    public PageResponse<ItemResponse> list(int page, int size) {
        Map<Long, String> supplierCodes = supplierRepository.findAll().stream()
                .collect(Collectors.toMap(Supplier::getId, Supplier::getSupplierCode));
        return PageResponse.of(
                itemRepository.findAll(PageResponse.pageable(page, size, Sort.by("itemCode"))),
                item -> ItemResponse.of(item, supplierCodes.get(item.getDefaultSupplierId())));
    }

    @Transactional
    public ItemResponse create(ItemCreateRequest request) {
        if (itemRepository.existsByItemCode(request.itemCode())) {
            throw BusinessException.duplicateCode("itemCode", request.itemCode());
        }
        Supplier supplier = findSupplier(request.defaultSupplierCode());
        Item item = Item.create(request.itemCode(), request.shortCode(), request.name(), request.itemType(),
                request.procurementType(), request.leadTimeHours(), request.safetyStock(), request.lotSize(),
                supplier == null ? null : supplier.getId());
        itemRepository.save(item);
        // 같은 트랜잭션 안에서 전달된다. BUY 품목이면 inventory가 재고 0인 행을 만든다(FR-BOM-01).
        events.publishEvent(new ItemRegisteredEvent(item.getId(), item.getItemCode(), item.getProcurementType()));
        return ItemResponse.of(item, request.defaultSupplierCode());
    }

    @Transactional
    public ItemResponse update(String itemCode, ItemUpdateRequest request) {
        Item item = findItem(itemCode);
        Supplier supplier = findSupplier(request.defaultSupplierCode());
        item.update(request.name(), request.leadTimeHours(), request.safetyStock(), request.lotSize(),
                supplier == null ? null : supplier.getId());
        return ItemResponse.of(item, request.defaultSupplierCode());
    }

    /** 삭제가 아니라 비활성화다. BOM에 쓰이는 품목은 비활성화할 수 없다. */
    @Transactional
    public void deactivate(String itemCode) {
        Item item = findItem(itemCode);
        if (itemUsageChecker.isUsedInBom(item.getId())) {
            throw new BusinessException(ErrorCode.ITEM_IN_USE);
        }
        item.deactivate();
    }

    private Item findItem(String itemCode) {
        return itemRepository.findByItemCode(itemCode)
                .orElseThrow(() -> BusinessException.notFound("품목", itemCode));
    }

    private Supplier findSupplier(String supplierCode) {
        if (supplierCode == null || supplierCode.isBlank()) {
            return null;
        }
        return supplierRepository.findBySupplierCode(supplierCode)
                .orElseThrow(() -> BusinessException.notFound("협력사", supplierCode));
    }
}
