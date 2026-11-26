package com.nexora.service;

import com.nexora.entity.Invoice;
import com.nexora.enums.InvoiceStatus;
import com.nexora.repository.CreditNoteRepository;
import com.nexora.repository.PaymentAllocationRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Balance of an invoice: what it cost, what has been paid, what has been credited, and what is still owed.
 *
 * <p>outstanding = grand total − credit notes − active payments applied to the invoice. Status follows from it:
 * PAID means settled (paid, credited, or both), PARTIALLY_PAID means some money has moved, ISSUED means nothing has.
 */
@Service
public class InvoiceBalanceService {

    private final PaymentAllocationRepository allocations;
    private final CreditNoteRepository creditNotes;

    public InvoiceBalanceService(PaymentAllocationRepository allocations, CreditNoteRepository creditNotes) {
        this.allocations = allocations;
        this.creditNotes = creditNotes;
    }

    public record Balance(BigDecimal grandTotal, BigDecimal paid, BigDecimal credited, BigDecimal outstanding) {
    }

    @Transactional(readOnly = true)
    public Balance of(Invoice invoice) {
        BigDecimal paid = allocations.sumActiveForInvoice(invoice.getId());
        BigDecimal credited = creditNotes.sumGrandTotalForInvoice(invoice.getId());
        BigDecimal outstanding = invoice.getGrandTotal().subtract(credited).subtract(paid);
        return new Balance(invoice.getGrandTotal(), paid, credited, outstanding);
    }

    /** Sets the status of a live invoice from its balance. Cancelled invoices keep their status. */
    @Transactional
    public Balance refresh(Invoice invoice) {
        Balance balance = of(invoice);
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            return balance;
        }
        if (balance.outstanding().signum() <= 0) {
            invoice.setStatus(InvoiceStatus.PAID);
        } else if (balance.paid().signum() > 0 || balance.credited().signum() > 0) {
            invoice.setStatus(InvoiceStatus.PARTIALLY_PAID);
        } else {
            invoice.setStatus(InvoiceStatus.ISSUED);
        }
        return balance;
    }
}
