package com.daun.partflow.purchase.api;

import com.daun.partflow.common.api.PageResponse;
import com.daun.partflow.purchase.application.PurchaseOrderService;
import com.daun.partflow.purchase.domain.PoStatus;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    public PurchaseOrderController(PurchaseOrderService purchaseOrderService) {
        this.purchaseOrderService = purchaseOrderService;
    }

    /** 관리자용 발주 조회. status는 여러 개 줄 수 있고 없으면 전체다. */
    @GetMapping("/api/purchase-orders")
    public PageResponse<PurchaseOrderResponse> list(@RequestParam(required = false) List<PoStatus> status,
            @RequestParam(required = false) String itemCode,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return purchaseOrderService.list(null, status, itemCode, page, size);
    }

    /** 협력사가 자기 발주를 조회한다(FR-PO-01). 예: ?status=SENT&status=PARTIAL */
    @GetMapping("/api/suppliers/{code}/purchase-orders")
    public PageResponse<PurchaseOrderResponse> listBySupplier(@PathVariable String code,
            @RequestParam(required = false) List<PoStatus> status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return purchaseOrderService.list(code, status, null, page, size);
    }

    /** 수동 발주(FR-PO-03). CREATED로 만들어지고 /send로 보낸다. */
    @PostMapping("/api/purchase-orders")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderResponse create(@Valid @RequestBody PurchaseOrderRequest request) {
        return purchaseOrderService.createManual(request);
    }

    @PostMapping("/api/purchase-orders/{poNo}/send")
    public PurchaseOrderResponse send(@PathVariable String poNo) {
        return purchaseOrderService.send(poNo);
    }

    @PostMapping("/api/purchase-orders/{poNo}/ack")
    public PurchaseOrderResponse ack(@PathVariable String poNo) {
        return purchaseOrderService.ack(poNo);
    }

    @PostMapping("/api/purchase-orders/{poNo}/cancel")
    public PurchaseOrderResponse cancel(@PathVariable String poNo) {
        return purchaseOrderService.cancel(poNo);
    }
}
