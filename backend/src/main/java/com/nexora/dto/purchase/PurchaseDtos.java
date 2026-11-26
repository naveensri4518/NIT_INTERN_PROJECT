package com.nexora.dto.purchase;

import com.nexora.enums.ItemType;
import com.nexora.enums.PurchaseStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class PurchaseDtos {

    private PurchaseDtos() {
    }

    /**
     * One purchased material. quantity and unitPrice are in unitId, the unit on the supplier's bill. The receipt
     * converts the quantity into the material's stock unit.
     */
    public record PurchaseLineRequest(
            @NotNull ItemType itemType,
            @NotNull Long itemId,
            @NotNull @Positive BigDecimal quantity,
            @NotNull Long unitId,
            @NotNull @PositiveOrZero BigDecimal unitPrice,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal gstRate) {
    }

    public record PurchaseRequest(
            @NotNull Long supplierId,
            @NotBlank @Size(max = 50) String supplierInvoiceNo,
            @NotNull LocalDate purchaseDate,
            @Size(max = 500) String notes,
            @NotEmpty List<@Valid PurchaseLineRequest> items) {
    }

    public record PurchaseLineResponse(
            Long id,
            ItemType itemType,
            Long itemId,
            String itemCode,
            String itemName,
            BigDecimal quantity,
            String unitCode,
            BigDecimal unitPrice,
            BigDecimal gstRate,
            BigDecimal taxableAmount,
            BigDecimal taxAmount,
            BigDecimal lineTotal) {
    }

    public record PurchaseResponse(
            Long id,
            String purchaseNo,
            Long supplierId,
            String supplierName,
            String supplierInvoiceNo,
            LocalDate purchaseDate,
            PurchaseStatus status,
            BigDecimal taxableTotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            String notes,
            List<PurchaseLineResponse> items) {
    }
}
