package com.daun.partflow.inventory.application;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.inventory.api.InventoryResponse;
import com.daun.partflow.inventory.api.LotResponse;
import com.daun.partflow.inventory.domain.LotStatus;
import com.daun.partflow.inventory.infra.InventoryMapper;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.infra.ItemRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 재고·LOT 조회. */
@Service
@Transactional(readOnly = true)
public class InventoryQueryService {

    private final InventoryMapper inventoryMapper;
    private final ItemRepository itemRepository;

    public InventoryQueryService(InventoryMapper inventoryMapper, ItemRepository itemRepository) {
        this.inventoryMapper = inventoryMapper;
        this.itemRepository = itemRepository;
    }

    public PageResponse<InventoryResponse> inventory(int page, int size) {
        int pageSize = pageSize(size);
        int pageNo = Math.max(page, 0);
        long total = inventoryMapper.countInventory();
        List<InventoryResponse> content = inventoryMapper.findInventory((long) pageNo * pageSize, pageSize)
                .stream().map(InventoryResponse::of).toList();
        return new PageResponse<>(content, pageNo, pageSize, total, totalPages(total, pageSize));
    }

    public PageResponse<LotResponse> lots(String itemCode, LotStatus status, int page, int size) {
        Long itemId = itemCode == null || itemCode.isBlank() ? null : itemRepository.findByItemCode(itemCode)
                .map(Item::getId).orElseThrow(() -> BusinessException.notFound("품목", itemCode));
        String statusName = status == null ? null : status.name();
        int pageSize = pageSize(size);
        int pageNo = Math.max(page, 0);
        long total = inventoryMapper.countLots(itemId, statusName);
        List<LotResponse> content = inventoryMapper.findLots(itemId, statusName, (long) pageNo * pageSize, pageSize)
                .stream().map(LotResponse::of).toList();
        return new PageResponse<>(content, pageNo, pageSize, total, totalPages(total, pageSize));
    }

    private static int pageSize(int size) {
        return Math.min(Math.max(size, 1), PageResponse.MAX_SIZE);
    }

    private static int totalPages(long total, int pageSize) {
        return (int) Math.ceil((double) total / pageSize);
    }
}
