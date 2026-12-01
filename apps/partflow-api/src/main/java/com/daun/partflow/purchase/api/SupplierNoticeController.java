package com.daun.partflow.purchase.api;

import com.daun.partflow.purchase.application.SupplierNoticeService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SupplierNoticeController {

    private final SupplierNoticeService supplierNoticeService;

    public SupplierNoticeController(SupplierNoticeService supplierNoticeService) {
        this.supplierNoticeService = supplierNoticeService;
    }

    @PostMapping("/api/suppliers/{code}/notices")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierNoticeResponse register(@PathVariable String code,
            @Valid @RequestBody SupplierNoticeRequest request) {
        return supplierNoticeService.register(code, request);
    }
}
