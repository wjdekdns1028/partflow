package com.daun.partflow.master.application;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.master.api.SpecResponse;
import com.daun.partflow.master.api.SupplierResponse;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.domain.SpecOption;
import com.daun.partflow.master.infra.ItemRepository;
import com.daun.partflow.master.infra.SpecOptionRepository;
import com.daun.partflow.master.infra.SpecRepository;
import com.daun.partflow.master.infra.SupplierRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 협력사·사양 조회. */
@Service
@Transactional(readOnly = true)
public class MasterQueryService {

    private final SupplierRepository supplierRepository;
    private final SpecRepository specRepository;
    private final SpecOptionRepository specOptionRepository;
    private final ItemRepository itemRepository;

    public MasterQueryService(SupplierRepository supplierRepository, SpecRepository specRepository,
            SpecOptionRepository specOptionRepository, ItemRepository itemRepository) {
        this.supplierRepository = supplierRepository;
        this.specRepository = specRepository;
        this.specOptionRepository = specOptionRepository;
        this.itemRepository = itemRepository;
    }

    public PageResponse<SupplierResponse> suppliers(int page, int size) {
        return PageResponse.of(
                supplierRepository.findAll(PageResponse.pageable(page, size, Sort.by("supplierCode"))),
                SupplierResponse::of);
    }

    public PageResponse<SpecResponse> specs(int page, int size) {
        return PageResponse.of(
                specRepository.findAll(PageResponse.pageable(page, size, Sort.by("specCode"))),
                spec -> new SpecResponse(spec.getSpecCode(), spec.getName(),
                        itemRepository.findById(spec.getFgItemId()).map(Item::getItemCode).orElse(null),
                        specOptionRepository.findBySpecIdOrderByOptionCode(spec.getId()).stream()
                                .map(SpecOption::getOptionCode).toList()));
    }
}
