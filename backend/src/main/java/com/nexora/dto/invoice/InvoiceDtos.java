package com.nexora.dto.invoice;

import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.PaymentMode;
import com.nexora.enums.PaymentStatus;
import com.nexora.enums.SupplyType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class InvoiceDtos {

    private InvoiceDtos() {
    }

    /** Issues an invoice from an approved order. Amounts, tax and the number are set by the server. */
    public record InvoiceCreateRequest(
            @NotNull Long salesOrderId,
            LocalDate invoiceDate) {
    }

    public record InvoiceCancelRequest(
            @NotBlank @Size(max = 255) String reason) {
    }

    public record InvoiceLineResponse(
            Long id,
            Long productId,
            String productSku,
            String productName,
            String hsnCode,
            String unitCode,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal gstRate,
            BigDecimal taxableAmount,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal igstAmount,
            BigDecimal lineTotal) {
    }

    /** Invoice row in the list. outstanding is the balance still to be settled. */
    public record InvoiceSummaryResponse(
            Long id,
            String invoiceNo,
            String financialYear,
            LocalDate invoiceDate,
            LocalDate dueDate,
            Long customerId,
            String customerName,
            InvoiceStatus status,
            SupplyType supplyType,
            BigDecimal grandTotal,
            BigDecimal outstanding) {
    }

    /** Seller as printed on the invoice. */
    public record PartyView(
            String name,
            String gstin,
            String address,
            String stateCode,
            String stateName) {
    }

    public record PaymentLine(
            Long paymentId,
            String paymentNo,
            LocalDate paymentDate,
            BigDecimal allocatedAmount,
            PaymentMode mode,
            String referenceNo,
            PaymentStatus status) {
    }

    public record CreditNoteRef(
            Long id,
            String creditNoteNo,
            LocalDate creditNoteDate,
            String reason,
            BigDecimal grandTotal) {
    }

    public record HistoryEntry(
            Instant occurredAt,
            String actor,
            String action,
            String details) {
    }

    /** Full invoice with its balance, payments, credit notes and audit history. */
    public record InvoiceDetailResponse(
            Long id,
            String invoiceNo,
            String financialYear,
            int invoiceSequence,
            LocalDate invoiceDate,
            LocalDate dueDate,
            InvoiceStatus status,
            String cancelReason,
            Long salesOrderId,
            String issuedBy,
            PartyView seller,
            PartyView buyer,
            String buyerGstin,
            String placeOfSupply,
            String placeOfSupplyName,
            SupplyType supplyType,
            BigDecimal taxableTotal,
            BigDecimal cgstTotal,
            BigDecimal sgstTotal,
            BigDecimal igstTotal,
            BigDecimal grandTotal,
            String amountInWords,
            BigDecimal paid,
            BigDecimal credited,
            BigDecimal outstanding,
            List<InvoiceLineResponse> lines,
            List<PaymentLine> payments,
            List<CreditNoteRef> creditNotes,
            List<HistoryEntry> history) {
    }
}