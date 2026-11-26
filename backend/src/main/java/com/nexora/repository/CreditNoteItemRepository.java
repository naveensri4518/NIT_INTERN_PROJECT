package com.nexora.repository;

import com.nexora.entity.CreditNoteItem;
import java.math.BigDecimal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CreditNoteItemRepository extends JpaRepository<CreditNoteItem, Long> {

    /** Quantity already credited against one invoice line. */
    @Query("select coalesce(sum(c.quantity), 0) from CreditNoteItem c where c.invoiceItem.id = :invoiceItemId")
    BigDecimal sumCreditedForInvoiceItem(@Param("invoiceItemId") Long invoiceItemId);
}