package com.nexora.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Run cost arithmetic on the NIT Murukku benchmark, and the rounding rules. */
class ProductCostingTest {

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(d(expected)), () -> "expected " + expected + " but was " + actual);
    }

    @Test
    void benchmarkMaterialLinesAreTheIssueTimesTheAverageRate() {
        // Rates as valued at production: flour 43.125 (after the purchase), oil 140, spice mix 200, pouch 2.50, carton 15.
        assertDecimal("1725.00", ProductCosting.lineCost(d("40"), d("43.125")));
        assertDecimal("1470.00", ProductCosting.lineCost(d("10.5"), d("140")));
        assertDecimal("240.00", ProductCosting.lineCost(d("1.2"), d("200")));
        assertDecimal("485.00", ProductCosting.lineCost(d("194"), d("2.5")));
        assertDecimal("135.00", ProductCosting.lineCost(d("9"), d("15")));
    }

    @Test
    void benchmarkRunTotalAndCostPerPacket() {
        BigDecimal raw = d("1725.00").add(d("1470.00")).add(d("240.00"));
        BigDecimal packaging = d("485.00").add(d("135.00"));
        assertDecimal("3435.00", raw);
        assertDecimal("620.00", packaging);

        // Labour 1,200 and gas 600 bring the run to 5,855.00. Divided by 188 good packets: 31.14361..., shown as 31.1436.
        BigDecimal total = raw.add(packaging).add(d("1200")).add(d("600"));
        assertDecimal("5855.00", total);
        assertDecimal("31.1436", ProductCosting.costPerPacket(total, d("188")));
    }

    @Test
    void costPerPacketIsNullWithoutGoodOutput() {
        assertNull(ProductCosting.costPerPacket(d("5855.00"), d("0")));
        assertNull(ProductCosting.costPerPacket(d("5855.00"), null));
    }

    @Test
    void marginIsSellingPriceLessCostAndAPercentOfPrice() {
        BigDecimal cost = ProductCosting.costPerPacket(d("5855.00"), d("188"));
        assertDecimal("8.8564", ProductCosting.marginPerPacket(d("40"), cost));
        assertDecimal("22.14", ProductCosting.marginPercent(d("40"), cost));
    }

    @Test
    void marginIsUnknownWithoutAPriceOrCost() {
        assertNull(ProductCosting.marginPerPacket(null, d("31.1436")));
        assertNull(ProductCosting.marginPercent(d("0"), d("31.1436")));
        assertNull(ProductCosting.marginPercent(d("40"), null));
    }

    @Test
    void lineCostRoundsHalfUpToPaise() {
        assertDecimal("0.01", ProductCosting.lineCost(d("1"), d("0.005")));
        assertDecimal("0.02", ProductCosting.lineCost(d("0.5"), d("0.035")));
    }
}
