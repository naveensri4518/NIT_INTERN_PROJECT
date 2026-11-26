package com.nexora.service;

import com.nexora.dto.receivable.ReceivableDtos.CustomerReceivable;
import com.nexora.dto.receivable.ReceivableDtos.CustomerStatement;
import com.nexora.dto.receivable.ReceivableDtos.ReceivablesSummary;
import com.nexora.dto.receivable.ReceivableDtos.StatementRow;
import com.nexora.entity.CreditNote;
import com.nexora.entity.Customer;
import com.nexora.entity.Invoice;
import com.nexora.entity.Payment;
import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.PaymentStatus;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.CreditNoteRepository;
import com.nexora.repository.CustomerRepository;
import com.nexora.repository.InvoiceRepository;
import com.nexora.repository.PaymentRepository;
import com.nexora.security.Access;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer outstanding balances and statements.
 *
 * <p>Outstanding = invoiced − credit notes − active payments applied to invoices. Advance is payments not yet
 * applied to any invoice. Overdue is the outstanding on invoices past their due date. Cancelled invoices are left out.
 */
@Service
public class ReceivablesService {

    private final InvoiceRepository invoices;
    private final CreditNoteRepository creditNotes;
    private final PaymentRepository payments;
    private final CustomerRepository customers;
    private final InvoiceBalanceService balances;
    private final PaymentService paymentService;

    public ReceivablesService(InvoiceRepository invoices,
                              CreditNoteRepository creditNotes,
                              PaymentRepository payments,
                              CustomerRepository customers,
                              InvoiceBalanceService balances,
                              PaymentService paymentService) {
        this.invoices = invoices;
        this.creditNotes = creditNotes;
        this.payments = payments;
        this.customers = customers;
        this.balances = balances;
        this.paymentService = paymentService;
    }

    @PreAuthorize(Access.INVOICE_READERS)
    @Transactional(readOnly = true)
    public ReceivablesSummary summary() {
        LocalDate today = LocalDate.now(InvoiceService.BUSINESS_ZONE);
        Map<Long, Row> byCustomer = new LinkedHashMap<>();
        for (Invoice invoice : invoices.findAll()) {
            if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
                continue;
            }
            Row row = byCustomer.computeIfAbsent(invoice.getCustomer().getId(), id -> new Row(invoice.getCustomer()));
            var balance = balances.of(invoice);
            row.invoiced = row.invoiced.add(invoice.getGrandTotal());
            row.credited = row.credited.add(balance.credited());
            row.paid = row.paid.add(balance.paid());
            if (balance.outstanding().signum() > 0) {
                row.openInvoices++;
                row.outstanding = row.outstanding.add(balance.outstanding());
                if (invoice.getDueDate().isBefore(today)) {
                    row.overdue = row.overdue.add(balance.outstanding());
                }
            }
        }
        for (Payment payment : payments.findAll()) {
            if (payment.getStatus() != PaymentStatus.ACTIVE) {
                continue;
            }
            Row row = byCustomer.computeIfAbsent(payment.getCustomer().getId(), id -> new Row(payment.getCustomer()));
            row.advance = row.advance.add(paymentService.unallocated(payment));
            if (row.lastPaymentDate == null || payment.getPaymentDate().isAfter(row.lastPaymentDate)) {
                row.lastPaymentDate = payment.getPaymentDate();
            }
        }

        List<CustomerReceivable> rows = byCustomer.values().stream()
                .map(Row::toDto)
                .sorted(Comparator.comparing(CustomerReceivable::outstanding).reversed()
                        .thenComparing(CustomerReceivable::customerName))
                .toList();
        BigDecimal outstanding = rows.stream().map(CustomerReceivable::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal overdue = rows.stream().map(CustomerReceivable::overdue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal advance = rows.stream().map(CustomerReceivable::advance).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReceivablesSummary(outstanding, overdue, advance, rows);
    }

    /**
     * A customer's account in date order: invoices as debits, credit notes and active payments as credits. The balance
     * column is positive while the customer owes money and negative while the customer has an advance.
     */
    @PreAuthorize(Access.INVOICE_READERS)
    @Transactional(readOnly = true)
    public CustomerStatement statement(Long customerId) {
        Customer customer = customers.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + customerId + " was not found."));
        List<Entry> entries = new ArrayList<>();
        for (Invoice invoice : invoices.findAll()) {
            if (invoice.getCustomer().getId().equals(customerId) && invoice.getStatus() != InvoiceStatus.CANCELLED) {
                entries.add(new Entry(invoice.getInvoiceDate(), 0, "INVOICE", invoice.getInvoiceNo(),
                        "Tax invoice, " + invoice.getGrandTotal().toPlainString(), invoice.getGrandTotal(), BigDecimal.ZERO));
            }
        }
        for (Payment payment : payments.findAll()) {
            if (payment.getCustomer().getId().equals(customerId) && payment.getStatus() == PaymentStatus.ACTIVE) {
                entries.add(new Entry(payment.getPaymentDate(), 2, "PAYMENT", payment.getPaymentNo(),
                        payment.getMode() + (payment.getReferenceNo() == null ? "" : " " + payment.getReferenceNo()),
                        BigDecimal.ZERO, payment.getAmount()));
            }
        }
        for (CreditNote note : creditNotes.findAll()) {
            if (note.getCustomer().getId().equals(customerId)) {
                entries.add(new Entry(note.getCreditNoteDate(), 1, "CREDIT_NOTE", note.getCreditNoteNo(),
                        note.getReason(), BigDecimal.ZERO, note.getGrandTotal()));
            }
        }
        entries.sort(Comparator.comparing(Entry::date).thenComparing(Entry::order));

        List<StatementRow> rows = new ArrayList<>();
        BigDecimal balance = BigDecimal.ZERO;
        for (Entry entry : entries) {
            balance = balance.add(entry.debit()).subtract(entry.credit());
            rows.add(new StatementRow(entry.date(), entry.type(), entry.reference(), entry.description(),
                    entry.debit(), entry.credit(), balance));
        }
        return new CustomerStatement(customerId, customer.getName(), balance, rows);
    }

    private record Entry(LocalDate date, int order, String type, String reference, String description,
                         BigDecimal debit, BigDecimal credit) {
    }

    /** Running totals for one customer. */
    private static final class Row {
        private final Customer customer;
        private long openInvoices;
        private BigDecimal invoiced = BigDecimal.ZERO;
        private BigDecimal credited = BigDecimal.ZERO;
        private BigDecimal paid = BigDecimal.ZERO;
        private BigDecimal outstanding = BigDecimal.ZERO;
        private BigDecimal overdue = BigDecimal.ZERO;
        private BigDecimal advance = BigDecimal.ZERO;
        private LocalDate lastPaymentDate;

        Row(Customer customer) {
            this.customer = customer;
        }

        CustomerReceivable toDto() {
            return new CustomerReceivable(customer.getId(), customer.getName(), customer.getStateName(), openInvoices,
                    invoiced, credited, paid, outstanding, overdue, advance, lastPaymentDate);
        }
    }
}
