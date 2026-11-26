package com.nexora.repository;

import com.nexora.entity.Invoice;
import com.nexora.enums.InvoiceStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceRepository extends JpaRepository<Invoice, Long>, JpaSpecificationExecutor<Invoice> {

    /** True when the order already has an invoice that is not cancelled. */
    boolean existsBySalesOrderIdAndStatusNot(Long salesOrderId, InvoiceStatus status);

    Optional<Invoice> findFirstBySalesOrderIdAndStatusNot(Long salesOrderId, InvoiceStatus status);

    boolean existsByFinancialYearAndInvoiceSequence(String financialYear, int invoiceSequence);

    /**
     * Locks the invoice row. Payments, credit notes and dispatches change an invoice's balance, so each of them
     * locks the invoice first. Two changes to the same invoice then run one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForUpdate(@Param("id") Long id);
}