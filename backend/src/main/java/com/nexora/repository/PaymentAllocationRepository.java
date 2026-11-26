package com.nexora.repository;

import com.nexora.entity.PaymentAllocation;
import com.nexora.enums.PaymentStatus;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, Long> {

    /** Money applied to an invoice by payments that are still active. Voided payments do not count. */
    @Query("""
            select coalesce(sum(a.amount), 0) from PaymentAllocation a
            where a.invoice.id = :invoiceId and a.payment.status = com.nexora.enums.PaymentStatus.ACTIVE
            """)
    BigDecimal sumActiveForInvoice(@Param("invoiceId") Long invoiceId);

    /** Money applied from one payment, including voided ones. Used to find the unallocated balance. */
    @Query("select coalesce(sum(a.amount), 0) from PaymentAllocation a where a.payment.id = :paymentId")
    BigDecimal sumForPayment(@Param("paymentId") Long paymentId);

    /** Money applied from a customer's active payments to invoices. */
    @Query("""
            select coalesce(sum(a.amount), 0) from PaymentAllocation a
            where a.payment.customer.id = :customerId and a.payment.status = com.nexora.enums.PaymentStatus.ACTIVE
            """)
    BigDecimal sumActiveForCustomer(@Param("customerId") Long customerId);

    List<PaymentAllocation> findByInvoiceIdOrderByIdAsc(Long invoiceId);

    List<PaymentAllocation> findByPaymentIdOrderByIdAsc(Long paymentId);
}