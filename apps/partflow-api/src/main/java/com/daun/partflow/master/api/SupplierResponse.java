package com.daun.partflow.master.api;

import com.daun.partflow.master.domain.Supplier;
import com.daun.partflow.master.domain.SupplierStatus;

public record SupplierResponse(String supplierCode, String name, SupplierStatus status) {

    public static SupplierResponse of(Supplier supplier) {
        return new SupplierResponse(supplier.getSupplierCode(), supplier.getName(), supplier.getStatus());
    }
}
