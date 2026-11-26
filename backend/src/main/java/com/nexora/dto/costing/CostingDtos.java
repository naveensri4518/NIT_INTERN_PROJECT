package com.nexora.dto.costing;

import com.nexora.enums.ItemType;
import com.nexora.enums.ProductionRunStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Cost views. Every cost shown comes from the snapshot stored on the run when it was completed, so the numbers do not
 * change when later purchases or price changes arrive. Amounts are in rupees. Per-packet figures are per good packet.
 */
public final class CostingDtos {

    private CostingDtos() {
    }

    /**
     * One completed run. The cost fields are null when the run has not been costed (only runs completed before the
     * costing backfill). overheadCost is labour, gas, electricity and other overheads.
     */
    public record RunCostSummary(
            Long runId,
            String runNo,
            Long productId,
            String productSku,
            String productName,
            LocalDate runDate,
            ProductionRunStatus status,
            boolean costed,
            BigDecimal goodPackets,
            BigDecimal rawMaterialCost,
            BigDecimal packagingCost,
            BigDecimal overheadCost,
            BigDecimal totalRunCost,
            BigDecimal costPerPacket,
            BigDecimal sellingPrice,
            BigDecimal grossMarginPerPacket,
            BigDecimal grossMarginPercent,
            String costingMethod,
            Instant costedAt) {
    }

    /** One material of a run. unitCost is the weighted average rate when the run consumed the material. */
    public record CostedMaterial(
            Long lineId,
            ItemType itemType,
            Long itemId,
            String itemCode,
            String itemName,
            String unitCode,
            BigDecimal issuedQuantity,
            BigDecimal damagedQuantity,
            BigDecimal unitCost,
            BigDecimal materialCost) {
    }

    public record RunCostDetail(
            RunCostSummary summary,
            BigDecimal labourCost,
            BigDecimal gasCost,
            BigDecimal electricityCost,
            BigDecimal otherOverheadCost,
            List<CostedMaterial> materials) {
    }

    /**
     * Costed runs of one product, added up. costPerPacket = totalRunCost ÷ goodPackets. revenue uses the selling price
     * stored on each run. estimatedGrossMargin = revenue − totalRunCost.
     */
    public record ProductProfitability(
            Long productId,
            String productSku,
            String productName,
            long costedRuns,
            BigDecimal goodPackets,
            BigDecimal totalRunCost,
            BigDecimal costPerPacket,
            BigDecimal currentSellingPrice,
            BigDecimal revenue,
            BigDecimal estimatedGrossMargin,
            BigDecimal grossMarginPercent) {
    }

    public record BackfillResponse(int runsCosted) {
    }
}
