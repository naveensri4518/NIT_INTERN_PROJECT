package com.nexora.repository;

import com.nexora.entity.CreditNote;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CreditNoteRepository extends JpaRepository<CreditNote, Long> {

    List<CreditNote> findByInvoiceIdOrderByIdAsc(Long invoiceId);

    @Query("select coalesce(sum(c.grandTotal), 0) from CreditNote c where c.invoice.id = :invoiceId")
    BigDecimal sumGrandTotalForInvoice(@Param("invoiceId") Long invoiceId);

    @Query("select coalesce(sum(c.grandTotal), 0) from CreditNote c where c.customer.id = :customerId")
    BigDecimal sumGrandTotalForCustomer(@Param("customerId") Long customerId);
}