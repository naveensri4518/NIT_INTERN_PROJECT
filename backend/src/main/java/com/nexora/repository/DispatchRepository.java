package com.nexora.repository;

import com.nexora.entity.Dispatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DispatchRepository extends JpaRepository<Dispatch, Long>, JpaSpecificationExecutor<Dispatch> {

    Page<Dispatch> findBySalesOrderId(Long salesOrderId, Pageable pageable);

    Page<Dispatch> findByInvoiceId(Long invoiceId, Pageable pageable);
}