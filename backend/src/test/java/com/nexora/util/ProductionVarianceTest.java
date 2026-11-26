package com.nexora.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Benchmark arithmetic from the NIT Murukku brief, and the tolerance rules. */
class ProductionVarianceTest {

    private static final BigDecimal TOLERANCE = new BigDecimal("3");

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(d(expected)), () -> "expected " + expected + " but was " + actual);
    }

    @Test
    void batchPlanMatchesTheBenchmarkBatch() {
        // One batch of 200 packets. Flour 40 kg, oil 10 L, spice mix 1.2 kg, pouches 200, cartons 10.
        assertDecimal("200", ProductionVariance.expectedOutput(d("200"), d("1")));
        assertDecimal("40", ProductionVariance.standardQuantity(d("40"), d("1")));
        assertDecimal("10", ProductionVariance.standardQuantity(d("10"), d("1")));
        assertDecimal("1.2", ProductionVariance.standardQuantity(d("1.2"), d("1")));
        assertDecimal("200", ProductionVariance.standardQuantity(d("200"), d("1")));
        assertDecimal("10", ProductionVariance.standardQuantity(d("10"), d("1")));
    }

    @Test
    void yieldVarianceOfTheBenchmarkIsMinusSixPercent() {
        // (188 - 200) / 200 × 100
        assertDecimal("-6", ProductionVariance.variancePercent(d("200"), d("188")));
        assertTrue(ProductionVariance.yieldAlert(d("200"), d("188"), TOLERANCE));
    }

    @Test
    void oilConsumptionVarianceOfTheBenchmarkIsPlusFivePercent() {
        // (10.5 - 10) / 10 × 100
        assertDecimal("5", ProductionVariance.variancePercent(d("10"), d("10.5")));
        assertTrue(ProductionVariance.consumptionAlert(d("10"), d("10.5"), TOLERANCE));
    }

    @Test
    void pouchReductionOfTheBenchmarkIsMinusThreePercentAndNotFlagged() {
        // 194 pouches used against 200 planned: (194 - 200) / 200 × 100
        assertDecimal("-3", ProductionVariance.variancePercent(d("200"), d("194")));
        assertFalse(ProductionVariance.consumptionAlert(d("200"), d("194"), TOLERANCE));
    }

    @Test
    void flourAndSpiceWithNoVarianceAreNotFlagged() {
        assertDecimal("0", ProductionVariance.variancePercent(d("40"), d("40")));
        assertFalse(ProductionVariance.consumptionAlert(d("40"), d("40"), TOLERANCE));
        assertFalse(ProductionVariance.consumptionAlert(d("1.2"), d("1.2"), TOLERANCE));
    }

    @Test
    void cartonReductionOfNinePiecesIsMinusTenPercentAndFlagged() {
        // 9 cartons used against 10 planned. The formula flags it, even though the brief does not list it.
        assertDecimal("-10", ProductionVariance.variancePercent(d("10"), d("9")));
        assertTrue(ProductionVariance.consumptionAlert(d("10"), d("9"), TOLERANCE));
    }

    @Test
    void toleranceBoundaryIsNotFlaggedButJustAboveItIs() {
        assertFalse(ProductionVariance.consumptionAlert(d("100"), d("103"), TOLERANCE));
        assertTrue(ProductionVariance.consumptionAlert(d("100"), d("103.01"), TOLERANCE));
        assertFalse(ProductionVariance.consumptionAlert(d("100"), d("97"), TOLERANCE));
        assertTrue(ProductionVariance.consumptionAlert(d("100"), d("96.99"), TOLERANCE));
    }

    @Test
    void materialWithNoPlanFlagsAnyUse() {
        assertNull(ProductionVariance.variancePercent(d("0"), d("2")));
        assertTrue(ProductionVariance.consumptionAlert(d("0"), d("2"), TOLERANCE));
        assertFalse(ProductionVariance.consumptionAlert(d("0"), d("0"), TOLERANCE));
    }

    @Test
    void plannedQuantityAddsTheBomWastageAllowance() {
        // 3.75 kg standard with a 2 % allowance is 3.825 kg.
        assertDecimal("3.825", ProductionVariance.plannedQuantity(d("3.75"), d("2")));
        assertDecimal("200", ProductionVariance.plannedQuantity(d("200"), d("0")));
    }

    @Test
    void expensePerGoodPacketOfTheBenchmarkIsRoundedToFourDecimals() {
        // (900 + 350) / 188 = 6.648936...
        assertDecimal("6.6489", ProductionVariance.costPerGoodUnit(d("1250"), d("188")));
        assertNull(ProductionVariance.costPerGoodUnit(d("1250"), d("0")));
    }
}
