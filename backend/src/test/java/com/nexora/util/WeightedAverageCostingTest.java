package com.nexora.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Weighted average valuation. Values are BigDecimal, so each expected value is exact. */
class WeightedAverageCostingTest {

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(d(expected)), () -> "expected " + expected + " but was " + actual);
    }

    @Test
    void flourBenchmarkAveragesOpeningStockAndPurchaseBeforeTheIssue() {
        // Opening 100 kg at 42 and purchase 60 kg at 45: (4200 + 2700) / 160 = 43.125.
        WeightedAverageCosting flour = new WeightedAverageCosting(d("42"));
        flour.apply(d("100"), d("42"));
        flour.apply(d("60"), d("45"));
        assertDecimal("43.125", flour.rate());

        // Issuing 40 kg is costed at the average in force, 43.125, so the 40 kg cost 1725.00.
        BigDecimal rate = flour.apply(d("-40"), null);
        assertDecimal("43.125", rate);
        assertDecimal("120", flour.quantityOnHand());
        assertDecimal("5175", flour.valueOnHand());
        assertDecimal("43.125", flour.rate());
    }

    @Test
    void aReceiptAfterAnIssueChangesTheRateOnlyForLaterIssues() {
        WeightedAverageCosting flour = new WeightedAverageCosting(d("42"));
        flour.apply(d("100"), d("42"));
        flour.apply(d("60"), d("45"));
        flour.apply(d("-40"), null);

        // Value 5175 + 60 × 80 = 9975 over 180 kg is 55.41666..., which rounds to 55.4167.
        flour.apply(d("60"), d("80"));
        assertDecimal("55.4167", flour.rate());
        assertDecimal("180", flour.quantityOnHand());
    }

    @Test
    void receiptWithoutUnitCostIsValuedAtTheCurrentAverageAndDoesNotMoveIt() {
        WeightedAverageCosting oil = new WeightedAverageCosting(d("1"));
        oil.apply(d("30"), d("140"));
        BigDecimal valued = oil.apply(d("10"), null);

        assertDecimal("140", valued);
        assertDecimal("140", oil.rate());
        assertDecimal("40", oil.quantityOnHand());
    }

    @Test
    void issueUsesTheAverageAndLeavesValueExact() {
        // Spice mix 0.3 kg at 0.1 and 0.3 kg at 0.2: value 0.09 over 0.6 kg, an average of 0.15.
        WeightedAverageCosting spice = new WeightedAverageCosting(d("0"));
        spice.apply(d("0.3"), d("0.1"));
        spice.apply(d("0.3"), d("0.2"));
        assertDecimal("0.15", spice.rate());

        // 0.2 kg out at 0.15 removes 0.03, leaving 0.06 over 0.4 kg.
        spice.apply(d("-0.2"), null);
        assertDecimal("0.06", spice.valueOnHand());
        assertDecimal("0.4", spice.quantityOnHand());
        assertDecimal("0.15", spice.rate());
    }

    @Test
    void fallsBackToStandardCostWhenNoStockIsOnHand() {
        WeightedAverageCosting carton = new WeightedAverageCosting(d("15"));
        assertDecimal("15", carton.rate());

        carton.apply(d("10"), d("12"));
        BigDecimal rate = carton.apply(d("-10"), null);
        assertDecimal("12", rate);

        // Empty again: the value is reset and the standard cost applies.
        assertDecimal("0", carton.valueOnHand());
        assertDecimal("15", carton.rate());
    }

    @Test
    void anIssueIsCostedAtTheAverageInForceWhenItHappened() {
        // The issue after the second receipt is costed at 20, the average at that moment, not at the first receipt's 10.
        WeightedAverageCosting a = new WeightedAverageCosting(d("0"));
        a.apply(d("10"), d("10"));
        assertDecimal("10", a.apply(d("-5"), null));

        WeightedAverageCosting b = new WeightedAverageCosting(d("0"));
        b.apply(d("10"), d("10"));
        b.apply(d("10"), d("30"));
        assertDecimal("20", b.apply(d("-5"), null));
    }
}
