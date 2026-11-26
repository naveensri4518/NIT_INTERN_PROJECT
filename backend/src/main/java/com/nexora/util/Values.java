package com.nexora.util;

import com.nexora.exception.BusinessRuleException;
import java.math.BigDecimal;

/** Small validation and normalization helpers shared by the service layer. */
public final class Values {

    /** Quantity precision supported by the database (DECIMAL(15,3)). */
    public static final int QUANTITY_SCALE = 3;

    private Values() {
    }

    /** Returns the trimmed value, or null when it is null or blank. */
    public static String nullIfBlank(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Rejects values with more decimal places than the database stores, instead of silently rounding them. */
    public static BigDecimal requireQuantityScale(BigDecimal value, String field) {
        if (value == null) {
            throw new BusinessRuleException(field + " is required.");
        }
        if (value.stripTrailingZeros().scale() > QUANTITY_SCALE) {
            throw new BusinessRuleException(field + " supports at most " + QUANTITY_SCALE + " decimal places.");
        }
        return value;
    }
}
