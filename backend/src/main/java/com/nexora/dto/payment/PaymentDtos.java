package com.nexora.dto.payment;

import com.nexora.enums.PaymentMode;
import com.nexora.enums.PaymentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** Amount of a payment applied to one invoice. */
    public record AllocationRequest(
            @NotNull Long invoiceId,
            @NotNull @Positive BigDecimal amount) {
    }

    /**
     * Records money received from a customer. allocations says which invoices it pays. Any remainder is refused unless
     * keepRemainderAsAdvance is true, in which case it is held as the customer's advance.
     */
    public record PaymentRequest(
            @NotNull Long customerId,
            @NotNull @Positive BigDecimal amount,
            @NotNull LocalDate paymentDate,
            @NotNull PaymentMode mode,
            @Size(max = 60) String referenceNo,
            @Size(max = 255) String remarks,
            Boolean keepRemainderAsAdvance,
            @NotNull List<@Valid AllocationRequest> allocations) {
    }

    /** Applies part of a payment's unallocated balance (its advance) to an invoice. */
    public record ApplyAdvanceRequest(
            @NotNull Long invoiceId,
            @NotNull @Positive BigDecimal amount) {
    }

    public record VoidPaymentRequest(
            @NotBlank @Size(max = 255) String reason) {
    }

    public record AllocationResponse(
            Long invoiceId,
            String invoiceNo,
            BigDecimal amount) {
    }

    public record PaymentResponse(
            Long id,
            String paymentNo,
            Long customerId,
            String customerName,
            BigDecimal amount,
            LocalDate paymentDate,
            PaymentMode mode,
            String referenceNo,
            String remarks,
            PaymentStatus status,
            String receivedBy,
            BigDecimal unallocatedAmount,
            List<AllocationResponse> allocations,
            String voidReason,
            String voidedBy,
            Instant voidedAt) {
    }
}