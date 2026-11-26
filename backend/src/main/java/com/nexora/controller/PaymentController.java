package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.payment.PaymentDtos.ApplyAdvanceRequest;
import com.nexora.dto.payment.PaymentDtos.PaymentRequest;
import com.nexora.dto.payment.PaymentDtos.PaymentResponse;
import com.nexora.dto.payment.PaymentDtos.VoidPaymentRequest;
import com.nexora.enums.PaymentStatus;
import com.nexora.security.Access;
import com.nexora.service.PaymentService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @GetMapping
    @PreAuthorize(Access.INVOICE_READERS)
    public PageResponse<PaymentResponse> list(
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) Long invoiceId,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return payments.list(customerId, invoiceId, status, from, to, pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Access.INVOICE_READERS)
    public PaymentResponse get(@PathVariable Long id) {
        return payments.get(id);
    }

    /** Records a payment, split across the listed invoices. Overpayment is refused unless held as advance. */
    @PostMapping
    @PreAuthorize(Access.ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse record(@Valid @RequestBody PaymentRequest request) {
        return payments.record(request);
    }

    /** Applies part of a payment's unallocated advance to an invoice. */
    @PostMapping("/{id}/allocations")
    @PreAuthorize(Access.ADMIN)
    public PaymentResponse applyAdvance(@PathVariable Long id, @Valid @RequestBody ApplyAdvanceRequest request) {
        return payments.applyAdvance(id, request);
    }

    @PostMapping("/{id}/void")
    @PreAuthorize(Access.ADMIN)
    public PaymentResponse voidPayment(@PathVariable Long id, @Valid @RequestBody VoidPaymentRequest request) {
        return payments.voidPayment(id, request);
    }
}