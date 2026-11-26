package com.nexora.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nexora.entity.UnitOfMeasure;
import com.nexora.enums.UnitType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.util.UnitConverter.ItemRule;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class UnitConverterTest {

    private static final UnitOfMeasure KG = unit("KG", UnitType.MASS, "1000");
    private static final UnitOfMeasure G = unit("G", UnitType.MASS, "1");
    private static final UnitOfMeasure L = unit("L", UnitType.VOLUME, "1000");
    private static final UnitOfMeasure PCS = unit("PCS", UnitType.COUNT, "1");
    private static final UnitOfMeasure CTN = unit("CTN", UnitType.COUNT, null);
    private static final UnitOfMeasure PKT = unit("PKT", UnitType.COUNT, null);

    private static UnitOfMeasure unit(String code, UnitType type, String baseFactor) {
        UnitOfMeasure unit = new UnitOfMeasure();
        unit.setCode(code);
        unit.setUnitType(type);
        unit.setBaseFactor(baseFactor == null ? null : new BigDecimal(baseFactor));
        return unit;
    }

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    @Test
    void kilogramsConvertToGramsThroughTheGlobalRule() {
        BigDecimal grams = UnitConverter.convert(d("2.5"), KG, G, null);
        assertEquals(0, grams.compareTo(d("2500")));
    }

    @Test
    void gramsConvertToKilogramsExactlyWhenTheResultHasThreeDecimals() {
        BigDecimal kilograms = UnitConverter.convert(d("1500"), G, KG, null);
        assertEquals(0, kilograms.compareTo(d("1.5")));
        BigDecimal oneGram = UnitConverter.convert(d("1"), G, KG, null);
        assertEquals(0, oneGram.compareTo(d("0.001")));
    }

    @Test
    void litresConvertToMillilitresThroughTheVolumeRule() {
        UnitOfMeasure ml = unit("ML", UnitType.VOLUME, "1");
        assertEquals(0, UnitConverter.convert(d("0.75"), L, ml, null).compareTo(d("750")));
    }

    @Test
    void sameUnitReturnsTheQuantityUnchanged() {
        assertEquals(0, UnitConverter.convert(d("7"), KG, KG, null).compareTo(d("7")));
    }

    @Test
    void itemRuleConvertsCartonsToPieces() {
        BigDecimal pieces = UnitConverter.convert(d("2"), CTN, PCS, new ItemRule(d("24"), false));
        assertEquals(0, pieces.compareTo(d("48")));
    }

    @Test
    void invertedItemRuleConvertsPiecesBackToCartons() {
        // The stored rule is 1 CTN = 24 PCS. Converting 48 PCS to CTN divides by 24.
        BigDecimal cartons = UnitConverter.convert(d("48"), PCS, CTN, new ItemRule(d("24"), true));
        assertEquals(0, cartons.compareTo(d("2")));
    }

    @Test
    void invertedItemRuleLeavesFractionsThatCannotBeStoredExactly() {
        // 1 PCS is 1/24 of a carton. That is not a three-decimal quantity, so callers must reject it.
        BigDecimal cartons = UnitConverter.convert(d("1"), PCS, CTN, new ItemRule(d("24"), true));
        assertFalse(cartons.stripTrailingZeros().scale() <= 3);
    }

    @Test
    void packetsWithoutAnItemRuleAreRejected() {
        BusinessRuleException error = assertThrows(BusinessRuleException.class,
                () -> UnitConverter.convert(d("1"), PKT, PCS, null));
        assertTrue(error.getMessage().contains("PKT"));
    }

    @Test
    void differentDimensionsWithoutAnItemRuleAreRejected() {
        assertThrows(BusinessRuleException.class, () -> UnitConverter.convert(d("1"), KG, L, null));
    }

    @Test
    void globalRuleAppliesOnlyWithinOneDimensionWithBaseFactors() {
        assertTrue(UnitConverter.hasGlobalRule(KG, G));
        assertFalse(UnitConverter.hasGlobalRule(CTN, PCS));
        assertFalse(UnitConverter.hasGlobalRule(KG, L));
    }

    @Test
    void roundQuantityUsesThreeDecimalsHalfUp() {
        assertEquals(0, UnitConverter.roundQuantity(d("0.0005")).compareTo(d("0.001")));
        assertEquals(0, UnitConverter.roundQuantity(d("0.0004")).compareTo(d("0.000")));
    }
}
