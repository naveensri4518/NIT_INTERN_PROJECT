package com.nexora.util;

import com.nexora.entity.UnitOfMeasure;
import com.nexora.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Converts quantities between units.
 *
 * <p>Two sources of conversion are used, in this order:
 * <ol>
 *   <li>The global rule. Units of the same dimension (mass, volume, count) convert through their base factors,
 *       for example 2.5 KG = 2500 G.</li>
 *   <li>An item rule. Packets and cartons convert through a rule stored for the item, for example 1 CTN = 24 PCS.</li>
 * </ol>
 * Division is carried to six decimal places with half-up rounding. Callers decide how much precision they accept:
 * a purchase receipt requires exact three-decimal quantities, while production rounds the issue to three decimals.
 */
public final class UnitConverter {

    private static final int DIVISION_SCALE = 6;

    private UnitConverter() {
    }

    /**
     * An item-specific rule. When inverted is false, one from-unit equals factor to-units.
     * When inverted is true, the stored rule runs the other way: one to-unit equals factor from-units.
     */
    public record ItemRule(BigDecimal factor, boolean inverted) {
    }

    /**
     * Converts quantity from one unit to another. The rule may be null when no item rule applies.
     *
     * @throws BusinessRuleException when neither the global rule nor the item rule covers the pair
     */
    public static BigDecimal convert(BigDecimal quantity, UnitOfMeasure from, UnitOfMeasure to, ItemRule rule) {
        if (from.getCode().equals(to.getCode())) {
            return quantity;
        }
        if (sameDimension(from, to)) {
            return quantity.multiply(from.getBaseFactor())
                    .divide(to.getBaseFactor(), DIVISION_SCALE, RoundingMode.HALF_UP);
        }
        if (rule != null) {
            return rule.inverted()
                    ? quantity.divide(rule.factor(), DIVISION_SCALE, RoundingMode.HALF_UP)
                    : quantity.multiply(rule.factor());
        }
        throw new BusinessRuleException("No conversion from " + from.getCode() + " to " + to.getCode()
                + " for this item. Define a unit conversion for the item first.");
    }

    /** True when both units have a global base factor in the same dimension. */
    public static boolean hasGlobalRule(UnitOfMeasure from, UnitOfMeasure to) {
        return sameDimension(from, to);
    }

    /** Rounds a quantity to the three decimal places the database stores. */
    public static BigDecimal roundQuantity(BigDecimal quantity) {
        return quantity.setScale(Values.QUANTITY_SCALE, RoundingMode.HALF_UP);
    }

    private static boolean sameDimension(UnitOfMeasure from, UnitOfMeasure to) {
        return from.getUnitType() == to.getUnitType()
                && from.getBaseFactor() != null
                && to.getBaseFactor() != null;
    }
}
