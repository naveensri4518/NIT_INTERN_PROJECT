package com.nexora.service;

import com.nexora.config.CompanyProperties;
import com.nexora.dto.common.PageResponse;
import com.nexora.dto.invoice.InvoiceDtos.CreditNoteRef;
import com.nexora.dto.invoice.InvoiceDtos.HistoryEntry;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceCancelRequest;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceCreateRequest;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceDetailResponse;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceLineResponse;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceSummaryResponse;
import com.nexora.dto.invoice.InvoiceDtos.PartyView;
import com.nexora.dto.invoice.InvoiceDtos.PaymentLine;
import com.nexora.entity.Customer;
import com.nexora.entity.Invoice;
import com.nexora.entity.InvoiceItem;
import com.nexora.entity.SalesOrder;
import com.nexora.entity.SalesOrderItem;
import com.nexora.enums.DocumentType;
import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.SalesOrderEventType;
import com.nexora.enums.SalesOrderStatus;
import com.nexora.enums.SupplyType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.ConflictException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.AuditLogRepository;
import com.nexora.repository.CreditNoteRepository;
import com.nexora.repository.DispatchItemRepository;
import com.nexora.repository.InvoiceRepository;
import com.nexora.repository.PaymentAllocationRepository;
import com.nexora.repository.SalesOrderRepository;
import com.nexora.security.Access;
import com.nexora.util.AmountInWords;
import com.nexora.util.FinancialYear;
import com.nexora.util.GstCalculator;
import jakarta.persistence.criteria.Predicate;
import java.util.Map;
import java.math.BigDecimal;
import java.util.Map;
import java.time.LocalDate;
import java.util.Map;
import java.time.ZoneId;
import java.util.Map;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GST tax invoices.
 *
 * <p>An invoice is issued from an approved order. It takes the next number in the financial year, snapshots the seller
 * and buyer, and splits the tax by place of supply: intra-state supplies carry CGST and SGST, inter-state supplies carry
 * IGST. A posted invoice is never deleted. It can be cancelled only while nothing has been paid, credited or dispatched.
 * Anything else is corrected with a credit note.
 */
@Service
public class InvoiceService {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int PAYMENT_TERM_DAYS = 30;

    private final InvoiceRepository invoices;
    private final SalesOrderRepository orders;
    private final DocumentNumbering numbering;
    private final CompanyProperties company;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final SalesOrderEvents events;
    private final InvoiceBalanceService balances;
    private final DispatchItemRepository dispatchItems;
    private final CreditNoteRepository creditNotes;
    private final PaymentAllocationRepository allocations;
    private final AuditLogRepository auditLogs;

    public InvoiceService(InvoiceRepository invoices,
                          SalesOrderRepository orders,
                          DocumentNumbering numbering,
                          CompanyProperties company,
                          CurrentUserService currentUser,
                          AuditService audit,
                          SalesOrderEvents events,
                          InvoiceBalanceService balances,
                          DispatchItemRepository dispatchItems,
                          CreditNoteRepository creditNotes,
                          PaymentAllocationRepository allocations,
                          AuditLogRepository auditLogs) {
        this.invoices = invoices;
        this.orders = orders;
        this.numbering = numbering;
        this.company = company;
        this.currentUser = currentUser;
        this.audit = audit;
        this.events = events;
        this.balances = balances;
        this.dispatchItems = dispatchItems;
        this.creditNotes = creditNotes;
        this.allocations = allocations;
        this.auditLogs = auditLogs;
    }

    /** Issues an invoice from an approved order. The order is locked, so it can be invoiced only once. */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public InvoiceDetailResponse create(InvoiceCreateRequest request) {
        SalesOrder order = orders.findByIdForUpdate(request.salesOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Sales order " + request.salesOrderId() + " was not found."));
        if (invoices.existsBySalesOrderIdAndStatusNot(order.getId(), InvoiceStatus.CANCELLED)) {
            throw new ConflictException("Sales order " + order.getOrderNo() + " is already invoiced.");
        }
        if (order.getStatus() != SalesOrderStatus.APPROVED) {
            throw new BusinessRuleException("Only approved sales orders can be invoiced. " + order.getOrderNo()
                    + " is " + order.getStatus() + ".");
        }

        LocalDate date = request.invoiceDate() == null ? LocalDate.now(BUSINESS_ZONE) : request.invoiceDate();
        String financialYear = FinancialYear.of(date);
        int sequence = numbering.next(DocumentType.INVOICE, financialYear);
        Customer customer = order.getCustomer();
        SupplyType supplyType = customer.getStateCode().equals(company.stateCode())
                ? SupplyType.INTRA_STATE : SupplyType.INTER_STATE;

        Invoice invoice = new Invoice();
        invoice.setInvoiceNo(DocumentNumbering.format(DocumentType.INVOICE, financialYear, sequence));
        invoice.setFinancialYear(financialYear);
        invoice.setInvoiceSequence(sequence);
        invoice.setSalesOrder(order);
        invoice.setCustomer(customer);
        invoice.setInvoiceDate(date);
        invoice.setDueDate(date.plusDays(PAYMENT_TERM_DAYS));
        invoice.setSellerName(company.name());
        invoice.setSellerGstin(company.gstin());
        invoice.setSellerAddress(company.address());
        invoice.setSellerStateCode(company.stateCode());
        invoice.setSellerStateName(company.stateName());
        invoice.setBuyerName(customer.getName());
        invoice.setBuyerBillingAddress(customer.getBillingAddress());
        invoice.setBuyerStateName(customer.getStateName());
        invoice.setCustomerGstin(customer.getGstin());
        invoice.setPlaceOfSupply(customer.getStateCode());
        invoice.setPlaceOfSupplyName(customer.getStateName());
        invoice.setSupplyType(supplyType);
        invoice.setStatus(InvoiceStatus.ISSUED);
        invoice.setIssuedBy(currentUser.current());

        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        BigDecimal grand = BigDecimal.ZERO;
        for (SalesOrderItem line : order.getItems()) {
            // The order line already holds the rounded tax, so the invoice splits that amount and does not recompute it.
            GstCalculator.TaxSplit split = GstCalculator.split(line.getTaxAmount(), supplyType);
            InvoiceItem item = new InvoiceItem();
            item.setInvoice(invoice);
            item.setSalesOrderItem(line);
            item.setProduct(line.getProduct());
            item.setProductName(line.getProduct().getName());
            item.setUnitCode(line.getProduct().getUnit().getCode());
            item.setHsnCode(line.getProduct().getHsnCode());
            item.setQuantity(line.getQuantity());
            item.setUnitPrice(line.getUnitPrice());
            item.setGstRate(line.getGstRate());
            item.setTaxableAmount(line.getTaxableAmount());
            item.setCgstAmount(split.cgst());
            item.setSgstAmount(split.sgst());
            item.setIgstAmount(split.igst());
            item.setLineTotal(line.getLineTotal());
            invoice.getItems().add(item);

            taxable = taxable.add(line.getTaxableAmount());
            cgst = cgst.add(split.cgst());
            sgst = sgst.add(split.sgst());
            igst = igst.add(split.igst());
            grand = grand.add(line.getLineTotal());
        }
        invoice.setTaxableTotal(taxable);
        invoice.setCgstTotal(cgst);
        invoice.setSgstTotal(sgst);
        invoice.setIgstTotal(igst);
        invoice.setGrandTotal(grand);

        Invoice saved = invoices.save(invoice);
        order.setStatus(SalesOrderStatus.INVOICED);
        events.record(order, SalesOrderEventType.INVOICED, saved.getInvoiceNo() + " for " + grand.toPlainString());
        audit.recordChange("INVOICE_ISSUED", "INVOICE", String.valueOf(saved.getId()),
                saved.getInvoiceNo() + " for " + order.getOrderNo() + ", total " + grand.toPlainString()
                        + ", " + supplyType,
                null, AuditSnapshots.invoice(saved));
        return detail(saved);
    }

    /**
     * Cancels an invoice that has no payments, credit notes or dispatches. The reason is kept. The invoice number stays
     * used, so the record remains visible in the sequence.
     */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public InvoiceDetailResponse cancel(Long id, InvoiceCancelRequest request) {
        Invoice invoice = lockedInvoice(id);
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException("Invoice " + invoice.getInvoiceNo() + " is already cancelled.");
        }
        var balance = balances.of(invoice);
        if (balance.paid().signum() > 0 || balance.credited().signum() > 0) {
            throw new BusinessRuleException("Invoice " + invoice.getInvoiceNo()
                    + " has payments or credit notes. Correct it with a credit note instead of cancelling it.");
        }
        if (dispatchItems.countByDispatchInvoiceIdAndDispatchStatusNot(invoice.getId(),
                com.nexora.enums.DispatchStatus.CANCELLED) > 0) {
            throw new BusinessRuleException("Invoice " + invoice.getInvoiceNo()
                    + " has goods dispatched against it. Correct it with a credit note and a sales return instead.");
        }

        Map<String, Object> before = AuditSnapshots.invoice(invoice);
        invoice.setStatus(InvoiceStatus.CANCELLED);
        invoice.setCancelReason(request.reason().trim());
        invoice.setCancelledAt(java.time.Instant.now());
        invoice.setCancelledBy(currentUser.current());
        SalesOrder order = invoice.getSalesOrder();
        if (order != null && order.getStatus() == SalesOrderStatus.INVOICED) {
            order.setStatus(SalesOrderStatus.APPROVED);
            events.record(order, SalesOrderEventType.INVOICE_CANCELLED,
                    invoice.getInvoiceNo() + " cancelled: " + invoice.getCancelReason());
        }
        audit.recordChange("INVOICE_CANCELLED", "INVOICE", String.valueOf(id),
                invoice.getInvoiceNo() + ": " + invoice.getCancelReason(),
                before, AuditSnapshots.invoice(invoice));
        return detail(invoice);
    }

    @PreAuthorize(Access.INVOICE_READERS)
    @Transactional(readOnly = true)
    public PageResponse<InvoiceSummaryResponse> list(InvoiceStatus status, Long customerId, LocalDate from,
                                                     LocalDate to, Pageable pageable) {
        Specification<Invoice> spec = (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (status != null) {
                conditions.add(cb.equal(root.get("status"), status));
            }
            if (customerId != null) {
                conditions.add(cb.equal(root.get("customer").get("id"), customerId));
            }
            if (from != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("invoiceDate"), from));
            }
            if (to != null) {
                conditions.add(cb.lessThanOrEqualTo(root.get("invoiceDate"), to));
            }
            return cb.and(conditions.toArray(new Predicate[0]));
        };
        return PageResponse.from(invoices.findAll(spec, pageable).map(invoice -> new InvoiceSummaryResponse(
                invoice.getId(), invoice.getInvoiceNo(), invoice.getFinancialYear(), invoice.getInvoiceDate(),
                invoice.getDueDate(), invoice.getCustomer().getId(), invoice.getCustomer().getName(),
                invoice.getStatus(), invoice.getSupplyType(), invoice.getGrandTotal(),
                invoice.getStatus() == InvoiceStatus.CANCELLED ? BigDecimal.ZERO : balances.of(invoice).outstanding())));
    }

    @PreAuthorize(Access.INVOICE_READERS)
    @Transactional(readOnly = true)
    public InvoiceDetailResponse get(Long id) {
        return detail(find(id));
    }

    /** Loads the invoice for an update. Its balance changes are serialised on this row. */
    Invoice lockedInvoice(Long id) {
        return invoices.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice " + id + " was not found."));
    }

    Invoice find(Long id) {
        return invoices.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice " + id + " was not found."));
    }

    /** Builds the full view of an invoice. Must run inside a transaction, because it reads lazy relations. */
    InvoiceDetailResponse detail(Invoice invoice) {
        var balance = balances.of(invoice);
        List<InvoiceLineResponse> lines = invoice.getItems().stream().map(item -> new InvoiceLineResponse(
                item.getId(),
                item.getProduct().getId(),
                item.getProduct().getSku(),
                item.getProductName(),
                item.getHsnCode(),
                item.getUnitCode(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.getGstRate(),
                item.getTaxableAmount(),
                item.getCgstAmount(),
                item.getSgstAmount(),
                item.getIgstAmount(),
                item.getLineTotal())).toList();
        List<PaymentLine> payments = allocations.findByInvoiceIdOrderByIdAsc(invoice.getId()).stream()
                .map(a -> new PaymentLine(a.getPayment().getId(), a.getPayment().getPaymentNo(),
                        a.getPayment().getPaymentDate(), a.getAmount(), a.getPayment().getMode(),
                        a.getPayment().getReferenceNo(), a.getPayment().getStatus()))
                .toList();
        List<CreditNoteRef> credits = creditNotes.findByInvoiceIdOrderByIdAsc(invoice.getId()).stream()
                .map(c -> new CreditNoteRef(c.getId(), c.getCreditNoteNo(), c.getCreditNoteDate(), c.getReason(),
                        c.getGrandTotal()))
                .toList();
        List<HistoryEntry> history = auditLogs
                .findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc("INVOICE", String.valueOf(invoice.getId()))
                .stream()
                .map(entry -> new HistoryEntry(entry.getOccurredAt(), entry.getUsername(), entry.getAction(),
                        entry.getDetails()))
                .toList();
        return new InvoiceDetailResponse(
                invoice.getId(),
                invoice.getInvoiceNo(),
                invoice.getFinancialYear(),
                invoice.getInvoiceSequence(),
                invoice.getInvoiceDate(),
                invoice.getDueDate(),
                invoice.getStatus(),
                invoice.getCancelReason(),
                invoice.getSalesOrder() == null ? null : invoice.getSalesOrder().getId(),
                invoice.getIssuedBy().getUsername(),
                new PartyView(invoice.getSellerName(), invoice.getSellerGstin(), invoice.getSellerAddress(),
                        invoice.getSellerStateCode(), invoice.getSellerStateName()),
                new PartyView(invoice.getBuyerName(), invoice.getCustomerGstin(), invoice.getBuyerBillingAddress(),
                        invoice.getPlaceOfSupply(), invoice.getBuyerStateName()),
                invoice.getCustomerGstin(),
                invoice.getPlaceOfSupply(),
                invoice.getPlaceOfSupplyName(),
                invoice.getSupplyType(),
                invoice.getTaxableTotal(),
                invoice.getCgstTotal(),
                invoice.getSgstTotal(),
                invoice.getIgstTotal(),
                invoice.getGrandTotal(),
                AmountInWords.rupees(invoice.getGrandTotal()),
                balance.paid(),
                balance.credited(),
                invoice.getStatus() == InvoiceStatus.CANCELLED ? BigDecimal.ZERO : balance.outstanding(),
                lines,
                payments,
                credits,
                history);
    }
}
