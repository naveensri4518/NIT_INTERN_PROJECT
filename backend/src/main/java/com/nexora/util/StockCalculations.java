package com.nexora.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Pure stock arithmetic. Kept free of Spring and the database so each rule can be tested directly. */
public final class StockCalculations {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int DIVISION_SCALE = 6;

    private StockCalculations() {
    }

    /**
     * Quantity of one BOM line needed for a production output:
     * bomQuantity * producedQuantity / batchOutputQuantity, in the BOM line unit.
     */
    public static BigDecimal bomRequirement(BigDecimal bomQuantity, BigDecimal producedQuantity,
                                            BigDecimal batchOutputQuantity) {
        return bomQuantity.multiply(producedQuantity)
                .divide(batchOutputQuantity, DIVISION_SCALE, RoundingMode.HALF_UP);
    }

    /** Material lost in production: issue * wastagePercent / 100, rounded to three decimals. */
    public static BigDecimal wastage(BigDecimal issueQuantity, BigDecimal wastagePercent) {
        return issueQuantity.multiply(wastagePercent)
                .divide(HUNDRED, Values.QUANTITY_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Balance after each signed movement, in the order given. Positive values add stock, negative values remove it.
     * The last element equals the sum of all movements.
     */
    public static List<BigDecimal> runningBalances(List<BigDecimal> signedQuantities) {
        List<BigDecimal> balances = new ArrayList<>(signedQuantities.size());
        BigDecimal running = BigDecimal.ZERO;
        for (BigDecimal quantity : signedQuantities) {
            running = running.add(quantity);
            balances.add(running);
        }
        return balances;
    }
}
