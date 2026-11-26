package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.payment.PaymentDtos.AllocationRequest;
import com.nexora.dto.payment.PaymentDtos.AllocationResponse;
import com.nexora.dto.payment.PaymentDtos.ApplyAdvanceRequest;
import com.nexora.dto.payment.PaymentDtos.PaymentRequest;
import com.nexora.dto.payment.PaymentDtos.PaymentResponse;
import com.nexora.dto.payment.PaymentDtos.VoidPaymentRequest;
import com.nexora.entity.Customer;
import com.nexora.entity.Invoice;
import com.nexora.entity.Payment;
import com.nexora.entity.PaymentAllocation;
import com.nexora.enums.DocumentType;
import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.PaymentMode;
import com.nexora.enums.PaymentStatus;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.CustomerRepository;
import com.nexora.repository.PaymentAllocationRepository;
import com.nexora.repository.PaymentRepository;
import com.nexora.security.Access;
import com.nexora.util.FinancialYear;
import com.nexora.util.Values;
import jakarta.persistence.criteria.Predicate;
import java.util.Map;
import java.math.BigDecimal;
import java.util.Map;
import java.math.RoundingMode;
import java.util.Map;
import java.time.Instant;
import java.util.Map;
import java.time.LocalDate;
import java.util.Map;
import java.util.ArrayList;
import java.util.Map;
import java.util.Comparator;
import java.util.Map;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payments from customers.
 *
 * <p>A payment is split across invoices through allocations. Each allocation is checked against the invoice's balance
 * under a row lock, so a payment cannot overpay an invoice. Money left after the allocations is refused unless it is
 * explicitly held as advance. Advance can be applied to an invoice later. A payment is voided with a reason, never
 * deleted, and its allocations stop counting toward the invoices.
 */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final PaymentAllocationRepository allocations;
    private final CustomerRepository customers;
    private final InvoiceService invoices;
    private final InvoiceBalanceService balances;
    private final DocumentNumbering numbering;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public PaymentService(PaymentRepository payments,
                          PaymentAllocationRepository allocations,
                          CustomerRepository customers,
                          InvoiceService invoices,
                          InvoiceBalanceService balances,
                          DocumentNumbering numbering,
                          CurrentUserService currentUser,
                          AuditService audit) {
        this.payments = payments;
        this.allocations = allocations;
        this.customers = customers;
        this.invoices = invoices;
        this.balances = balances;
        this.numbering = numbering;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    /** Records a payment and applies it to the listed invoices. */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public PaymentResponse record(PaymentRequest request) {
        Customer customer = customers.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + request.customerId() + " was not found."));
        if (!customer.isActive()) {
            throw new BusinessRuleException("Customer " + customer.getCode() + " is inactive.");
        }
        BigDecimal amount = requireMoney(request.amount(), "Amount");
        String reference = Values.nullIfBlank(request.referenceNo());
        if (request.mode() != PaymentMode.CASH && reference == null) {
            throw new FieldValidationException("referenceNo", "is required for " + request.mode() + " payments");
        }

        Set<Long> seen = new HashSet<>();
        BigDecimal applied = BigDecimal.ZERO;
        for (AllocationRequest line : request.allocations()) {
            if (!seen.add(line.invoiceId())) {
                throw new FieldValidationException("allocations", "an invoice appears more than once");
            }
            applied = applied.add(requireMoney(line.amount(), "Allocation"));
        }
        if (applied.compareTo(amount) > 0) {
            throw new BusinessRuleException("The allocations (" + applied.toPlainString()
                    + ") are more than the payment (" + amount.toPlainString() + ").");
        }
        BigDecimal remainder = amount.subtract(applied);
        if (remainder.signum() > 0 && !Boolean.TRUE.equals(request.keepRemainderAsAdvance())) {
            throw new BusinessRuleException("The payment is " + remainder.toPlainString()
                    + " more than the invoices it covers. Reduce the amount, or hold the excess as customer advance.");
        }

        // Lock the invoices in id order, so two payments on the same invoices cannot deadlock.
        List<AllocationRequest> ordered = new ArrayList<>(request.allocations());
        ordered.sort(Comparator.comparing(AllocationRequest::invoiceId));
        List<Invoice> locked = new ArrayList<>();
        for (AllocationRequest line : ordered) {
            Invoice invoice = invoices.lockedInvoice(line.invoiceId());
            requireOpenForCustomer(invoice, customer, requireMoney(line.amount(), "Allocation"));
            locked.add(invoice);
        }

        LocalDate paymentDate = request.paymentDate();
        String financialYear = FinancialYear.of(paymentDate);
        Payment payment = new Payment();
        payment.setPaymentNo(DocumentNumbering.format(DocumentType.PAYMENT, financialYear,
                numbering.next(DocumentType.PAYMENT, financialYear)));
        payment.setCustomer(customer);
        payment.setAmount(amount);
        payment.setPaymentDate(paymentDate);
        payment.setMode(request.mode());
        payment.setReferenceNo(reference);
        payment.setRemarks(Values.nullIfBlank(request.remarks()));
        payment.setStatus(PaymentStatus.ACTIVE);
        payment.setReceivedBy(currentUser.current());

        for (AllocationRequest line : request.allocations()) {
            Invoice invoice = locked.stream().filter(i -> i.getId().equals(line.invoiceId())).findFirst().orElseThrow();
            payment.getAllocations().add(allocation(payment, invoice, requireMoney(line.amount(), "Allocation")));
        }

        Payment saved = payments.save(payment);
        for (Invoice invoice : locked) {
            balances.refresh(invoice);
        }
        audit.recordChange("PAYMENT_RECEIVED", "PAYMENT", String.valueOf(saved.getId()),
                saved.getPaymentNo() + " from " + customer.getCode() + " for " + amount.toPlainString()
                        + " by " + request.mode() + (reference == null ? "" : " ref " + reference)
                        + ", advance " + remainder.toPlainString(),
                null, AuditSnapshots.payment(saved));
        return toResponse(saved);
    }

    /** Applies part of a payment's advance to an invoice. */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public PaymentResponse applyAdvance(Long paymentId, ApplyAdvanceRequest request) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment " + paymentId + " was not found."));
        if (payment.getStatus() != PaymentStatus.ACTIVE) {
            throw new BusinessRuleException("Payment " + payment.getPaymentNo() + " is voided.");
        }
        BigDecimal amount = requireMoney(request.amount(), "Amount");
        BigDecimal unallocated = unallocated(payment);
        if (amount.compareTo(unallocated) > 0) {
            throw new BusinessRuleException("Only " + unallocated.toPlainString() + " of " + payment.getPaymentNo()
                    + " is unallocated advance.");
        }
        Invoice invoice = invoices.lockedInvoice(request.invoiceId());
        requireOpenForCustomer(invoice, payment.getCustomer(), amount);

        payment.getAllocations().add(allocation(payment, invoice, amount));
        payments.saveAndFlush(payment);
        balances.refresh(invoice);
        audit.record("ADVANCE_APPLIED", "PAYMENT", String.valueOf(paymentId),
                payment.getPaymentNo() + ": " + amount.toPlainString() + " applied to " + invoice.getInvoiceNo());
        return toResponse(payment);
    }

    /**
     * Voids a payment. The row stays, and its allocations stop counting. Invoices it paid become unpaid again. Voiding
     * is refused when the payment is already void.
     */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public PaymentResponse voidPayment(Long paymentId, VoidPaymentRequest request) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment " + paymentId + " was not found."));
        if (payment.getStatus() == PaymentStatus.VOIDED) {
            throw new BusinessRuleException("Payment " + payment.getPaymentNo() + " is already voided.");
        }
        List<Invoice> affected = payment.getAllocations().stream().map(PaymentAllocation::getInvoice).distinct().toList();
        for (Invoice invoice : affected) {
            invoices.lockedInvoice(invoice.getId());
        }
        Map<String, Object> before = AuditSnapshots.payment(payment);
        payment.setStatus(PaymentStatus.VOIDED);
        payment.setVoidReason(request.reason().trim());
        payment.setVoidedBy(currentUser.current());
        payment.setVoidedAt(Instant.now());
        payments.saveAndFlush(payment);
        for (Invoice invoice : affected) {
            balances.refresh(invoice);
        }
        audit.recordChange("PAYMENT_VOIDED", "PAYMENT", String.valueOf(paymentId),
                payment.getPaymentNo() + ": " + payment.getVoidReason(),
                before, AuditSnapshots.payment(payment));
        return toResponse(payment);
    }

    @PreAuthorize(Access.INVOICE_READERS)
    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> list(Long customerId, Long invoiceId, PaymentStatus status,
                                              LocalDate from, LocalDate to, Pageable pageable) {
        Specification<Payment> spec = (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (customerId != null) {
                conditions.add(cb.equal(root.get("customer").get("id"), customerId));
            }
            if (invoiceId != null) {
                conditions.add(cb.equal(root.join("allocations").get("invoice").get("id"), invoiceId));
            }
            if (status != null) {
                conditions.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("paymentDate"), from));
            }
            if (to != null) {
                conditions.add(cb.lessThanOrEqualTo(root.get("paymentDate"), to));
            }
            query.distinct(true);
            return cb.and(conditions.toArray(new Predicate[0]));
        };
        return PageResponse.from(payments.findAll(spec, pageable).map(this::toResponse));
    }

    @PreAuthorize(Access.INVOICE_READERS)
    @Transactional(readOnly = true)
    public PaymentResponse get(Long id) {
        return toResponse(payments.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment " + id + " was not found.")));
    }

    /** Amount of a payment not yet applied to any invoice. Zero for voided payments. */
    BigDecimal unallocated(Payment payment) {
        if (payment.getStatus() == PaymentStatus.VOIDED) {
            return BigDecimal.ZERO;
        }
        return payment.getAmount().subtract(allocations.sumForPayment(payment.getId()));
    }

    /** The invoice must be open, belong to the customer, and have enough balance for the amount. */
    private void requireOpenForCustomer(Invoice invoice, Customer customer, BigDecimal amount) {
        if (!invoice.getCustomer().getId().equals(customer.getId())) {
            throw new BusinessRuleException("Invoice " + invoice.getInvoiceNo() + " belongs to another customer.");
        }
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new BusinessRuleException("Invoice " + invoice.getInvoiceNo() + " is cancelled and cannot be paid.");
        }
        BigDecimal outstanding = balances.of(invoice).outstanding();
        if (amount.compareTo(outstanding) > 0) {
            throw new BusinessRuleException("The payment of " + amount.toPlainString() + " for " + invoice.getInvoiceNo()
                    + " is more than the " + outstanding.toPlainString() + " outstanding. Overpayment is not accepted.");
        }
    }

    private PaymentAllocation allocation(Payment payment, Invoice invoice, BigDecimal amount) {
        PaymentAllocation allocation = new PaymentAllocation();
        allocation.setPayment(payment);
        allocation.setInvoice(invoice);
        allocation.setAmount(amount);
        allocation.setAllocatedBy(currentUser.current());
        allocation.setAllocatedAt(Instant.now());
        return allocation;
    }

    private static BigDecimal requireMoney(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0) {
            throw new BusinessRuleException(field + " must be above zero.");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleException(field + " supports at most 2 decimal places.");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    PaymentResponse toResponse(Payment payment) {
        List<AllocationResponse> lines = payment.getAllocations().stream()
                .map(a -> new AllocationResponse(a.getInvoice().getId(), a.getInvoice().getInvoiceNo(), a.getAmount()))
                .toList();
        return new PaymentResponse(
                payment.getId(),
                payment.getPaymentNo(),
                payment.getCustomer().getId(),
                payment.getCustomer().getName(),
                payment.getAmount(),
                payment.getPaymentDate(),
                payment.getMode(),
                payment.getReferenceNo(),
                payment.getRemarks(),
                payment.getStatus(),
                payment.getReceivedBy().getUsername(),
                unallocated(payment),
                lines,
                payment.getVoidReason(),
                payment.getVoidedBy() == null ? null : payment.getVoidedBy().getUsername(),
                payment.getVoidedAt());
    }
}
