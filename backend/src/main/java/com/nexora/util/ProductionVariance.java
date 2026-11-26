package com.nexora.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Production arithmetic: planned quantities, expected output, variance percentages and tolerance alerts.
 * Pure functions, so every rule can be tested without the database.
 *
 * <p>Variance percentages are rounded to two decimals, half up. A variance is flagged when its absolute value is
 * strictly greater than the tolerance, so a variance equal to the tolerance is not flagged.
 */
public final class ProductionVariance {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ProductionVariance() {
    }

    /** Standard quantity of one BOM line for a number of batches, rounded to the stored precision. */
    public static BigDecimal standardQuantity(BigDecimal bomQuantity, BigDecimal batchCount) {
        return UnitConverter.roundQuantity(bomQuantity.multiply(batchCount));
    }

    /** Planned quantity: the standard quantity plus the BOM wastage allowance on it. */
    public static BigDecimal plannedQuantity(BigDecimal standardQuantity, BigDecimal wastagePercent) {
        return standardQuantity.add(StockCalculations.wastage(standardQuantity, wastagePercent));
    }

    /** Expected output of a run: batch count times the batch output of the BOM. */
    public static BigDecimal expectedOutput(BigDecimal batchOutputQuantity, BigDecimal batchCount) {
        return UnitConverter.roundQuantity(batchOutputQuantity.multiply(batchCount));
    }

    /**
     * ((actual - expected) / expected) × 100, rounded to two decimals.
     * Returns null when the expected value is zero, because the percentage is undefined.
     */
    public static BigDecimal variancePercent(BigDecimal expected, BigDecimal actual) {
        if (expected.signum() == 0) {
            return null;
        }
        return actual.subtract(expected)
                .multiply(HUNDRED)
                .divide(expected, 2, RoundingMode.HALF_UP);
    }

    /**
     * Consumption alert. A planned quantity of zero flags any actual use, because no percentage can express it.
     */
    public static boolean consumptionAlert(BigDecimal planned, BigDecimal actual, BigDecimal tolerancePercent) {
        if (planned.signum() == 0) {
            return actual.signum() != 0;
        }
        return exceeds(variancePercent(planned, actual), tolerancePercent);
    }

    /** Yield alert: flags when the output differs from the expected output by more than the tolerance. */
    public static boolean yieldAlert(BigDecimal expected, BigDecimal actual, BigDecimal tolerancePercent) {
        return exceeds(variancePercent(expected, actual), tolerancePercent);
    }

    /** Expenses per good unit, or null when nothing good was produced. */
    public static BigDecimal costPerGoodUnit(BigDecimal expenses, BigDecimal goodOutput) {
        if (goodOutput.signum() == 0) {
            return null;
        }
        return expenses.divide(goodOutput, 4, RoundingMode.HALF_UP);
    }

    static boolean exceeds(BigDecimal variancePercent, BigDecimal tolerancePercent) {
        return variancePercent != null && variancePercent.abs().compareTo(tolerancePercent) > 0;
    }
}
