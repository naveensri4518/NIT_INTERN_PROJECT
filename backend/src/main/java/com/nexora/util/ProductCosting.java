package com.nexora.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Cost arithmetic for production runs and products. Money is BigDecimal throughout.
 *
 * <p>Rounding rules:
 * <ul>
 *   <li>A material line cost is quantity × unit cost, rounded half up to 2 decimal places (paise).</li>
 *   <li>Run totals are sums of rounded amounts, so they add up to the paise shown on each line.</li>
 *   <li>Cost per packet is total run cost ÷ good packets, rounded half up to 4 decimal places.</li>
 *   <li>Margin per packet = selling price − cost per packet. Margin percent is of the selling price, 2 places.</li>
 * </ul>
 */
public final class ProductCosting {

    public static final int MONEY_SCALE = 2;
    public static final int PER_UNIT_SCALE = 4;

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ProductCosting() {
    }

    /** Cost of a quantity at a unit cost, rounded to paise. */
    public static BigDecimal lineCost(BigDecimal quantity, BigDecimal unitCost) {
        return quantity.multiply(unitCost).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** Total cost per good packet, or null when the run produced nothing good. */
    public static BigDecimal costPerPacket(BigDecimal totalRunCost, BigDecimal goodPackets) {
        if (goodPackets == null || goodPackets.signum() == 0) {
            return null;
        }
        return totalRunCost.divide(goodPackets, PER_UNIT_SCALE, RoundingMode.HALF_UP);
    }

    /** Selling price minus cost per packet. Null when either is unknown. */
    public static BigDecimal marginPerPacket(BigDecimal sellingPrice, BigDecimal costPerPacket) {
        if (sellingPrice == null || costPerPacket == null) {
            return null;
        }
        return sellingPrice.subtract(costPerPacket).setScale(PER_UNIT_SCALE, RoundingMode.HALF_UP);
    }

    /** Margin per packet as a percent of the selling price. Null when the price is unknown or zero. */
    public static BigDecimal marginPercent(BigDecimal sellingPrice, BigDecimal costPerPacket) {
        if (sellingPrice == null || costPerPacket == null || sellingPrice.signum() == 0) {
            return null;
        }
        return sellingPrice.subtract(costPerPacket).multiply(HUNDRED)
                .divide(sellingPrice, MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
