package com.nexora.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Moving weighted average cost of one material.
 *
 * <p>The rate is the value of the stock on hand divided by the quantity on hand. A receipt adds its quantity and its
 * value (quantity × unit cost). An issue takes quantity out at the rate in force just before the issue, and the value
 * removed is the same quantity × that rate. A receipt with no unit cost, such as a stock adjustment, is valued at the
 * current rate, so it does not move the average. When no stock is on hand the rate falls back to the item's standard
 * cost.
 *
 * <p>All arithmetic is BigDecimal. The rate is rounded half up to 4 decimal places. Value is kept exact, and only the
 * rate is rounded, so the value on hand is never rounded during replay.
 */
public final class WeightedAverageCosting {

    public static final int RATE_SCALE = 4;

    private final BigDecimal fallbackRate;
    private BigDecimal quantity = BigDecimal.ZERO;
    private BigDecimal value = BigDecimal.ZERO;

    /** @param fallbackRate rate used while no stock is on hand, normally the item's standard cost */
    public WeightedAverageCosting(BigDecimal fallbackRate) {
        this.fallbackRate = Objects.requireNonNull(fallbackRate, "fallbackRate").setScale(RATE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Applies one ledger row in order. A positive quantity is a receipt and a negative quantity is an issue.
     * unitCost is null when the row carries no cost.
     *
     * @return the rate that applied to this row: the receipt's unit cost, or the average used for the issue
     */
    public BigDecimal apply(BigDecimal signedQuantity, BigDecimal unitCost) {
        Objects.requireNonNull(signedQuantity, "signedQuantity");
        if (signedQuantity.signum() > 0) {
            BigDecimal rate = unitCost != null ? unitCost.setScale(RATE_SCALE, RoundingMode.HALF_UP) : rate();
            value = value.add(signedQuantity.multiply(rate));
            quantity = quantity.add(signedQuantity);
            return rate;
        }
        if (signedQuantity.signum() < 0) {
            return issue(signedQuantity.negate());
        }
        return rate();
    }

    private BigDecimal issue(BigDecimal amount) {
        BigDecimal rate = rate();
        value = value.subtract(amount.multiply(rate));
        quantity = quantity.subtract(amount);
        if (quantity.signum() == 0) {
            // Nothing left, so any rounding residue in the value is dropped.
            value = BigDecimal.ZERO;
        }
        return rate;
    }

    /** Current weighted average rate, or the fallback rate when no stock is on hand. */
    public BigDecimal rate() {
        if (quantity.signum() <= 0) {
            return fallbackRate;
        }
        return value.divide(quantity, RATE_SCALE, RoundingMode.HALF_UP);
    }

    public BigDecimal quantityOnHand() {
        return quantity;
    }

    public BigDecimal valueOnHand() {
        return value;
    }
}
