package com.nexora.dto.dispatch;

import com.nexora.enums.DispatchStatus;
import com.nexora.enums.InvoiceStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class DispatchDtos {

    private DispatchDtos() {
    }

    /** Quantity shipped against one invoice line. */
    public record DispatchLineRequest(
            @NotNull Long invoiceItemId,
            @NotNull @Positive BigDecimal quantity) {
    }

    /**
     * Records goods leaving the warehouse against an invoice. Stock is reduced when the dispatch is saved, and a line that
     * exceeds the remaining quantity or the stock on hand is refused.
     */
    public record DispatchRequest(
            @NotNull Long invoiceId,
            @NotNull LocalDate dispatchDate,
            @Size(max = 20) String vehicleNo,
            @Size(max = 100) String transporter,
            @NotEmpty List<@Valid DispatchLineRequest> items) {
    }

    public record DispatchLineResponse(
            Long id,
            Long invoiceItemId,
            Long productId,
            String productSku,
            String productName,
            String unitCode,
            BigDecimal quantity) {
    }

    public record DispatchResponse(
            Long id,
            String dispatchNo,
            Long invoiceId,
            String invoiceNo,
            Long salesOrderId,
            String orderNo,
            LocalDate dispatchDate,
            String vehicleNo,
            String transporter,
            DispatchStatus status,
            String dispatchedBy,
            List<DispatchLineResponse> items) {
    }

    /**
     * Quantity still to ship on one invoice line. remaining = invoiced − credited − dispatched. Credit notes reduce what
     * can be shipped, because the customer is no longer billed for those goods.
     */
    public record RemainingLineResponse(
            Long invoiceItemId,
            Long productId,
            String productSku,
            String productName,
            String unitCode,
            BigDecimal invoicedQuantity,
            BigDecimal creditedQuantity,
            BigDecimal dispatchedQuantity,
            BigDecimal remainingQuantity) {
    }

    /** An invoice that still has goods to ship. */
    public record OpenInvoiceResponse(
            Long invoiceId,
            String invoiceNo,
            String customerName,
            LocalDate invoiceDate,
            InvoiceStatus status,
            BigDecimal remainingQuantity) {
    }
}
