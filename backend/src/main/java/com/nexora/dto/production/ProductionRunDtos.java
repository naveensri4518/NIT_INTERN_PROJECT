package com.nexora.dto.production;

import com.nexora.enums.ItemType;
import com.nexora.enums.ProductionRunStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ProductionRunDtos {

    private ProductionRunDtos() {
    }

    /**
     * Plans a run from the active BOM. batchCount is the number of BOM batches to make, so the expected output is
     * batchCount times the BOM's batch output. Planning moves no stock.
     */
    public record ProductionRunRequest(
            @NotNull Long bomId,
            @NotNull @Positive BigDecimal batchCount,
            @NotNull LocalDate runDate,
            @Size(max = 120) String supervisorName) {
    }

    /** Actual material taken from stock for one run line. damagedQuantity is the part of actualIssued that was lost. */
    public record LineActualRequest(
            @NotNull Long lineId,
            @NotNull @PositiveOrZero BigDecimal actualIssued,
            @NotNull @PositiveOrZero BigDecimal damagedQuantity) {
    }

    /**
     * Completes a run and posts it to stock in one transaction. lines must cover every material on the run exactly once.
     * goodOutput is the finished product that passed inspection. Expenses are stored on the run.
     */
    public record CompleteRunRequest(
            @NotNull @PositiveOrZero BigDecimal goodOutput,
            @NotNull @PositiveOrZero BigDecimal labourExpense,
            /** Gas. Required, to keep the existing request shape. */
            @NotNull @PositiveOrZero BigDecimal gasPowerExpense,
            /** Optional. Null is treated as zero. */
            @PositiveOrZero BigDecimal electricityExpense,
            /** Optional. Null is treated as zero. Rent, maintenance and other overheads for the run. */
            @PositiveOrZero BigDecimal otherOverheadExpense,
            @NotEmpty List<@Valid LineActualRequest> lines,
            @Size(max = 255) String remarks) {
    }

    /** consumedQuantity is actualIssued minus damaged, and is null until the run is completed. */
    public record RunLineResponse(
            Long id,
            ItemType itemType,
            Long itemId,
            String itemCode,
            String itemName,
            String unitCode,
            BigDecimal standardQuantity,
            BigDecimal wastagePercent,
            BigDecimal plannedQuantity,
            BigDecimal actualIssuedQuantity,
            BigDecimal damagedQuantity,
            BigDecimal consumedQuantity,
            BigDecimal consumptionVariancePct,
            boolean consumptionAlert) {
    }

    public record ProductionRunResponse(
            Long id,
            String runNo,
            Long productId,
            String productSku,
            String productName,
            Long bomId,
            int bomVersion,
            BigDecimal batchOutputQuantity,
            BigDecimal batchCount,
            BigDecimal expectedOutput,
            BigDecimal goodOutput,
            BigDecimal yieldVariancePct,
            boolean yieldAlert,
            BigDecimal consumptionTolerancePct,
            BigDecimal yieldTolerancePct,
            BigDecimal labourExpense,
            BigDecimal gasPowerExpense,
            BigDecimal costPerGoodUnit,
            LocalDate runDate,
            String supervisorName,
            ProductionRunStatus status,
            boolean flagged,
            Instant startedAt,
            Instant completedAt,
            List<RunLineResponse> lines) {
    }

    /** Planned quantities for a BOM and batch count, with the stock on hand. Shown before a run is planned. */
    public record PreviewLine(
            ItemType itemType,
            Long itemId,
            String itemCode,
            String itemName,
            String unitCode,
            BigDecimal standardQuantity,
            BigDecimal plannedQuantity,
            BigDecimal availableQuantity,
            BigDecimal shortageQuantity) {
    }

    public record PreviewResponse(
            Long bomId,
            int bomVersion,
            BigDecimal batchCount,
            BigDecimal expectedOutput,
            boolean sufficient,
            List<PreviewLine> lines) {
    }
}