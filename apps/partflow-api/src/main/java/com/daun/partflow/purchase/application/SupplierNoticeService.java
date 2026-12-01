package com.daun.partflow.purchase.application;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.master.domain.Supplier;
import com.daun.partflow.master.infra.SupplierRepository;
import com.daun.partflow.purchase.api.SupplierNoticeRequest;
import com.daun.partflow.purchase.api.SupplierNoticeResponse;
import com.daun.partflow.purchase.domain.NoticeType;
import com.daun.partflow.purchase.domain.SupplierNotice;
import com.daun.partflow.purchase.domain.SupplierNoticeEvent;
import com.daun.partflow.purchase.infra.SupplierNoticeRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 협력사 통보(FR-SUP-01). HALT는 HALTED로, RESUME은 ACTIVE로 바꾸고, DELAY는 상태를 바꾸지 않고 기록만 한다.
 *
 * <p>MRP는 협력사 상태를 보지 않고 평소처럼 발주한다. 공급 지연은 현실처럼 생산 중단으로 드러난다.
 */
@Service
public class SupplierNoticeService {

    private final SupplierRepository supplierRepository;
    private final SupplierNoticeRepository noticeRepository;
    private final ApplicationEventPublisher events;

    public SupplierNoticeService(SupplierRepository supplierRepository, SupplierNoticeRepository noticeRepository,
            ApplicationEventPublisher events) {
        this.supplierRepository = supplierRepository;
        this.noticeRepository = noticeRepository;
        this.events = events;
    }

    @Transactional
    public SupplierNoticeResponse register(String supplierCode, SupplierNoticeRequest request) {
        Supplier supplier = supplierRepository.findBySupplierCode(supplierCode)
                .orElseThrow(() -> BusinessException.notFound("협력사", supplierCode));
        if (request.toAt() != null && request.toAt().isBefore(request.fromAt())) {
            throw BusinessException.invalidField("toAt", "종료 시각은 시작 시각보다 이를 수 없습니다");
        }

        if (request.type() == NoticeType.HALT) {
            supplier.halt();
        } else if (request.type() == NoticeType.RESUME) {
            supplier.resume();
        }
        SupplierNotice notice = noticeRepository.save(SupplierNotice.of(supplier.getId(), request.type(),
                request.message(), request.fromAt(), request.toAt()));
        events.publishEvent(new SupplierNoticeEvent(supplierCode, request.type().name(), request.fromAt(),
                request.toAt()));
        return new SupplierNoticeResponse(notice.getId(), supplierCode, request.type().name(), request.fromAt(),
                request.toAt(), request.message(), supplier.getStatus().name());
    }
}
