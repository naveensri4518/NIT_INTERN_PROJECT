package com.nexora.dto.credit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class CreditNoteDtos {

    private CreditNoteDtos() {
    }

    /** One invoice line and the quantity to credit against it. */
    public record CreditLineRequest(
            @NotNull Long invoiceItemId,
            @NotNull @Positive BigDecimal quantity) {
    }

    public record CreditNoteRequest(
            @NotBlank @Size(max = 255) String reason,
            LocalDate creditNoteDate,
            @NotEmpty List<@Valid CreditLineRequest> lines) {
    }

    public record CreditNoteLineResponse(
            Long invoiceItemId,
            String productName,
            String hsnCode,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal gstRate,
            BigDecimal taxableAmount,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal igstAmount,
            BigDecimal lineTotal) {
    }

    public record CreditNoteResponse(
            Long id,
            String creditNoteNo,
            String financialYear,
            Long invoiceId,
            String invoiceNo,
            LocalDate creditNoteDate,
            String reason,
            BigDecimal taxableTotal,
            BigDecimal cgstTotal,
            BigDecimal sgstTotal,
            BigDecimal igstTotal,
            BigDecimal grandTotal,
            List<CreditNoteLineResponse> lines) {
    }
}