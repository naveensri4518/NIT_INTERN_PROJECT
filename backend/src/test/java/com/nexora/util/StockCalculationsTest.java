package com.nexora.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class StockCalculationsTest {

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(d(expected)), () -> "expected " + expected + " but was " + actual);
    }

    @Test
    void requirementScalesTheBomLineToTheProducedQuantity() {
        // 1.5 kg per batch of 10. Producing 25 needs 3.75 kg.
        assertDecimal("3.75", StockCalculations.bomRequirement(d("1.5"), d("25"), d("10")));
    }

    @Test
    void requirementKeepsSixDecimalsBeforeRounding() {
        BigDecimal requirement = StockCalculations.bomRequirement(d("1"), d("1"), d("3"));
        assertDecimal("0.333333", requirement);
        assertDecimal("0.333", UnitConverter.roundQuantity(requirement));
    }

    @Test
    void wastageIsPercentageOfIssueRoundedToThreeDecimals() {
        assertDecimal("0.075", StockCalculations.wastage(d("3.750"), d("2")));
        assertDecimal("0.025", StockCalculations.wastage(d("1.000"), d("2.5")));
        assertDecimal("0", StockCalculations.wastage(d("3.750"), d("0")));
    }

    @Test
    void runningBalanceAddsEachSignedMovementInOrder() {
        List<BigDecimal> balances = StockCalculations.runningBalances(
                List.of(d("10"), d("-2.5"), d("0.5"), d("-8")));
        assertEquals(4, balances.size());
        assertDecimal("10", balances.get(0));
        assertDecimal("7.5", balances.get(1));
        assertDecimal("8", balances.get(2));
        assertDecimal("0", balances.get(3));
    }

    @Test
    void runningBalanceOfNoMovementsIsEmpty() {
        assertTrue(StockCalculations.runningBalances(List.of()).isEmpty());
    }
}
