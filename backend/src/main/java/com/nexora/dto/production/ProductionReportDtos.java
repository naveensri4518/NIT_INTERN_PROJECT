package com.nexora.dto.production;

import com.nexora.enums.ItemType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class ProductionReportDtos {

    private ProductionReportDtos() {
    }

    /** Totals per material across the runs in the report. Variance is planned against actual issued. */
    public record MaterialSummary(
            ItemType itemType,
            Long itemId,
            String itemCode,
            String itemName,
            String unitCode,
            BigDecimal plannedTotal,
            BigDecimal actualIssuedTotal,
            BigDecimal damagedTotal,
            BigDecimal consumptionVariancePct,
            long alertRuns) {
    }

    public record ProductSummary(
            Long productId,
            String productSku,
            String productName,
            long runCount,
            BigDecimal expectedOutput,
            BigDecimal goodOutput,
            BigDecimal yieldVariancePct,
            BigDecimal totalExpenses,
            BigDecimal costPerGoodUnit,
            List<MaterialSummary> materials) {
    }

    public record FlaggedRun(
            Long runId,
            String runNo,
            String productSku,
            LocalDate runDate,
            BigDecimal yieldVariancePct,
            boolean yieldAlert,
            List<String> consumptionAlerts) {
    }

    public record ProductionReportResponse(
            LocalDate from,
            LocalDate to,
            long runCount,
            long flaggedRunCount,
            List<ProductSummary> products,
            List<FlaggedRun> flaggedRuns) {
    }
}