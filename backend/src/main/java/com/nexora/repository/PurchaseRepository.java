package com.nexora.repository;

import com.nexora.entity.Purchase;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseRepository extends JpaRepository<Purchase, Long> {

    boolean existsBySupplierIdAndSupplierInvoiceNo(Long supplierId, String supplierInvoiceNo);
}
