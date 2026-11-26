package com.nexora.dto.inventory;

import com.nexora.enums.ItemType;
import com.nexora.enums.StockMovementType;
import com.nexora.enums.StockSourceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class InventoryDtos {

    private InventoryDtos() {
    }

    /**
     * Manual stock correction. quantity is signed: positive adds stock, negative removes it.
     * The unit comes from the item master, so the caller cannot record stock in a different unit.
     */
    public record StockAdjustmentRequest(
            @NotNull ItemType itemType,
            @NotNull Long itemId,
            @NotNull BigDecimal quantity,
            @NotBlank @Size(max = 255) String reason,
            /** Optional cost per stock unit of the stock added. Allowed only with a positive quantity. */
            @PositiveOrZero BigDecimal unitCost) {
    }

    /** Stock returned by a customer. quantity is positive and in the product's stock unit. */
    public record SalesReturnRequest(
            @NotNull Long productId,
            @NotNull @Positive BigDecimal quantity,
            Long dispatchId,
            @NotBlank @Size(max = 255) String reason) {
    }

    /**
     * Balance of one item. reorderLevel is null for products, which have no reorder level.
     * lowStock is true when the balance is at or below a positive reorder level.
     */
    public record StockBalanceResponse(
            ItemType itemType,
            Long itemId,
            String code,
            String name,
            String unitCode,
            BigDecimal balanceQuantity,
            BigDecimal reorderLevel,
            boolean lowStock) {
    }

    public record StockMovementResponse(
            Long id,
            StockMovementType movementType,
            BigDecimal quantity,
            String unitCode,
            ItemType itemType,
            Long itemId,
            String itemCode,
            StockSourceType sourceType,
            String sourceDocumentNo,
            Long sourceId,
            Long sourceLineId,
            BigDecimal unitCost,
            Instant recordedAt,
            String recordedBy,
            String remarks) {
    }

    /**
     * One row of the item ledger. quantityIn and quantityOut are both non-negative; the one that does not apply is zero.
     * runningBalance is the balance after this row.
     */
    public record LedgerEntryResponse(
            Long id,
            Instant recordedAt,
            ItemType itemType,
            Long itemId,
            String itemCode,
            String itemName,
            StockMovementType movementType,
            String sourceDocumentNo,
            StockSourceType sourceType,
            Long sourceId,
            BigDecimal quantityIn,
            BigDecimal quantityOut,
            BigDecimal runningBalance,
            String unitCode,
            String recordedBy,
            String remarks) {
    }

    /** Physical count for one item. countedQuantity is in the item's stock unit. */
    public record CountLine(
            @NotNull Long itemId,
            @NotNull @PositiveOrZero BigDecimal countedQuantity) {
    }

    public record ReconciliationRequest(
            @NotNull ItemType itemType,
            @NotEmpty List<@Valid CountLine> lines,
            @Size(max = 255) String remarks) {
    }

    public record ReconciliationLineResponse(
            Long itemId,
            String code,
            String name,
            String unitCode,
            BigDecimal bookQuantity,
            BigDecimal countedQuantity,
            BigDecimal differenceQuantity) {
    }

    /** documentNo is null when every counted quantity matched the book balance and no adjustment was posted. */
    public record ReconciliationResponse(
            String documentNo,
            ItemType itemType,
            int adjustedCount,
            List<ReconciliationLineResponse> lines) {
    }

    public record InventorySummaryResponse(
            long rawMaterialCount,
            long packagingMaterialCount,
            long finishedProductCount,
            long lowStockCount,
            List<StockBalanceResponse> lowStockItems) {
    }

    public record UnitConversionRequest(
            @NotNull ItemType itemType,
            @NotNull Long itemId,
            @NotNull Long fromUnitId,
            @NotNull Long toUnitId,
            @NotNull @DecimalMin(value = "0.000001") BigDecimal factor) {
    }

    public record UnitConversionResponse(
            Long id,
            ItemType itemType,
            Long itemId,
            Long fromUnitId,
            String fromUnitCode,
            Long toUnitId,
            String toUnitCode,
            BigDecimal factor) {
    }
}
