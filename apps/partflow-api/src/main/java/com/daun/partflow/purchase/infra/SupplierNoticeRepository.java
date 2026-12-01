package com.daun.partflow.purchase.infra;

import com.daun.partflow.purchase.domain.SupplierNotice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierNoticeRepository extends JpaRepository<SupplierNotice, Long> {
}
