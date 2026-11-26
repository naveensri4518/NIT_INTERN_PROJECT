package com.nexora.util;

import com.nexora.enums.SupplyType;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * GST arithmetic. The rate is the full GST rate, for example 5 for 5 %. An intra-state supply splits the tax in half,
 * so 5 % becomes 2.5 % CGST and 2.5 % SGST. An inter-state supply carries the whole tax as IGST.
 *
 * <p>Tax is rounded to paise. CGST is rounded half-up, and SGST takes the rest, so CGST and SGST always add up to the tax.
 */
public final class GstCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private GstCalculator() {
    }

    /** Tax split into the three heads. Only the heads that apply to the supply type are non-zero. */
    public record TaxSplit(BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {

        public BigDecimal total() {
            return cgst.add(sgst).add(igst);
        }
    }

    /** Tax on a taxable value at the given rate, rounded to paise. */
    public static BigDecimal tax(BigDecimal taxable, BigDecimal ratePercent) {
        return taxable.multiply(ratePercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** Splits a tax amount according to the supply type. */
    public static TaxSplit split(BigDecimal tax, SupplyType supplyType) {
        if (supplyType == SupplyType.INTER_STATE) {
            return new TaxSplit(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), tax);
        }
        BigDecimal cgst = tax.divide(TWO, 2, RoundingMode.HALF_UP);
        return new TaxSplit(cgst, tax.subtract(cgst), BigDecimal.ZERO.setScale(2));
    }

    /** Convenience: tax on a taxable value, split for the supply type. */
    public static TaxSplit split(BigDecimal taxable, BigDecimal ratePercent, SupplyType supplyType) {
        return split(tax(taxable, ratePercent), supplyType);
    }
}