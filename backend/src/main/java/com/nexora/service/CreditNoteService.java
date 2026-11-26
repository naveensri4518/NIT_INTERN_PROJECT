package com.nexora.service;

import com.nexora.dto.credit.CreditNoteDtos.CreditLineRequest;
import com.nexora.dto.credit.CreditNoteDtos.CreditNoteLineResponse;
import com.nexora.dto.credit.CreditNoteDtos.CreditNoteRequest;
import com.nexora.dto.credit.CreditNoteDtos.CreditNoteResponse;
import com.nexora.entity.CreditNote;
import com.nexora.entity.CreditNoteItem;
import com.nexora.entity.Invoice;
import com.nexora.entity.InvoiceItem;
import com.nexora.enums.DocumentType;
import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.SupplyType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.CreditNoteItemRepository;
import com.nexora.repository.CreditNoteRepository;
import com.nexora.repository.InvoiceItemRepository;
import com.nexora.security.Access;
import com.nexora.util.FinancialYear;
import com.nexora.util.GstCalculator;
import com.nexora.util.Values;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Credit notes correct a posted invoice. Each line credits a quantity of an invoice line at its original rate. Tax is
 * recalculated with the invoice's supply type, so the credit reverses the same CGST, SGST or IGST that was charged.
 *
 * <p>A credit note cannot exceed the balance still owed on the invoice. Refunds of money already received are not
 * handled here. Goods returned to the warehouse are recorded separately as a sales return.
 */
@Service
public class CreditNoteService {

    private final InvoiceService invoices;
    private final InvoiceBalanceService balances;
    private final DocumentNumbering numbering;
    private final CreditNoteRepository creditNotes;
    private final CreditNoteItemRepository creditNoteItems;
    private final InvoiceItemRepository invoiceItems;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public CreditNoteService(InvoiceService invoices,
                             InvoiceBalanceService balances,
                             DocumentNumbering numbering,
                             CreditNoteRepository creditNotes,
                             CreditNoteItemRepository creditNoteItems,
                             InvoiceItemRepository invoiceItems,
                             CurrentUserService currentUser,
                             AuditService audit) {
        this.invoices = invoices;
        this.balances = balances;
        this.numbering = numbering;
        this.creditNotes = creditNotes;
        this.creditNoteItems = creditNoteItems;
        this.invoiceItems = invoiceItems;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public CreditNoteResponse create(Long invoiceId, CreditNoteRequest request) {
        Invoice invoice = invoices.lockedInvoice(invoiceId);
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new BusinessRuleException("Invoice " + invoice.getInvoiceNo() + " is cancelled. Nothing can be credited.");
        }
        String reason = request.reason().trim();
        LocalDate date = request.creditNoteDate() == null
                ? LocalDate.now(InvoiceService.BUSINESS_ZONE) : request.creditNoteDate();

        CreditNote note = new CreditNote();
        note.setInvoice(invoice);
        note.setCustomer(invoice.getCustomer());
        note.setCreditNoteDate(date);
        note.setReason(reason);
        note.setIssuedBy(currentUser.current());
        note.setFinancialYear(FinancialYear.of(date));
        note.setCreditNoteSequence(numbering.next(DocumentType.CREDIT_NOTE, note.getFinancialYear()));
        note.setCreditNoteNo(DocumentNumbering.format(DocumentType.CREDIT_NOTE, note.getFinancialYear(),
                note.getCreditNoteSequence()));

        Set<Long> seen = new HashSet<>();
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        for (CreditLineRequest line : request.lines()) {
            if (!seen.add(line.invoiceItemId())) {
                throw new FieldValidationException("lines", "an invoice line appears more than once");
            }
            InvoiceItem source = invoiceItems.findById(line.invoiceItemId())
                    .orElseThrow(() -> new ResourceNotFoundException("Invoice line " + line.invoiceItemId() + " was not found."));
            if (!source.getInvoice().getId().equals(invoice.getId())) {
                throw new FieldValidationException("lines", "line " + line.invoiceItemId() + " belongs to another invoice");
            }
            BigDecimal quantity = Values.requireQuantityScale(line.quantity(), "Quantity");
            BigDecimal alreadyCredited = creditNoteItems.sumCreditedForInvoiceItem(source.getId());
            BigDecimal creditable = source.getQuantity().subtract(alreadyCredited);
            if (quantity.compareTo(creditable) > 0) {
                throw new BusinessRuleException("Credit quantity " + quantity.toPlainString() + " of "
                        + source.getProductName() + " exceeds the " + creditable.toPlainString()
                        + " still creditable on " + invoice.getInvoiceNo() + ".");
            }

            BigDecimal lineTaxable = quantity.multiply(source.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
            GstCalculator.TaxSplit split = GstCalculator.split(lineTaxable, source.getGstRate(), invoice.getSupplyType());
            CreditNoteItem item = new CreditNoteItem();
            item.setCreditNote(note);
            item.setInvoiceItem(source);
            item.setProduct(source.getProduct());
            item.setProductName(source.getProductName());
            item.setHsnCode(source.getHsnCode());
            item.setQuantity(quantity);
            item.setUnitPrice(source.getUnitPrice());
            item.setGstRate(source.getGstRate());
            item.setTaxableAmount(lineTaxable);
            item.setCgstAmount(split.cgst());
            item.setSgstAmount(split.sgst());
            item.setIgstAmount(split.igst());
            item.setLineTotal(lineTaxable.add(split.total()));
            note.getItems().add(item);

            taxable = taxable.add(lineTaxable);
            cgst = cgst.add(split.cgst());
            sgst = sgst.add(split.sgst());
            igst = igst.add(split.igst());
        }
        note.setTaxableTotal(taxable);
        note.setCgstTotal(cgst);
        note.setSgstTotal(sgst);
        note.setIgstTotal(igst);
        BigDecimal grand = taxable.add(cgst).add(sgst).add(igst);
        note.setGrandTotal(grand);

        BigDecimal outstanding = balances.of(invoice).outstanding();
        if (grand.compareTo(outstanding) > 0) {
            throw new BusinessRuleException("This credit note for " + grand.toPlainString()
                    + " is more than the " + outstanding.toPlainString() + " still owed on " + invoice.getInvoiceNo()
                    + ". Reduce the quantities. Refunds of money already received are not handled by credit notes.");
        }

        CreditNote saved = creditNotes.save(note);
        balances.refresh(invoice);
        audit.record("CREDIT_NOTE_ISSUED", "INVOICE", String.valueOf(invoice.getId()),
                saved.getCreditNoteNo() + " for " + grand.toPlainString() + ": " + reason);
        audit.recordChange("CREDIT_NOTE_ISSUED", "CREDIT_NOTE", String.valueOf(saved.getId()),
                saved.getCreditNoteNo() + " against " + invoice.getInvoiceNo() + ": " + reason,
                null, AuditSnapshots.creditNote(saved));
        return toResponse(saved, invoice);
    }

    CreditNoteResponse toResponse(CreditNote note, Invoice invoice) {
        return new CreditNoteResponse(
                note.getId(),
                note.getCreditNoteNo(),
                note.getFinancialYear(),
                invoice.getId(),
                invoice.getInvoiceNo(),
                note.getCreditNoteDate(),
                note.getReason(),
                note.getTaxableTotal(),
                note.getCgstTotal(),
                note.getSgstTotal(),
                note.getIgstTotal(),
                note.getGrandTotal(),
                note.getItems().stream().map(item -> new CreditNoteLineResponse(
                        item.getInvoiceItem().getId(),
                        item.getProductName(),
                        item.getHsnCode(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getGstRate(),
                        item.getTaxableAmount(),
                        item.getCgstAmount(),
                        item.getSgstAmount(),
                        item.getIgstAmount(),
                        item.getLineTotal())).toList());
    }
}
