package com.nexora.util;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

/** GST rules used by master data validation. */
public final class GstRules {

    /** GSTIN: 2-digit state code, 5 letters, 4 digits, 1 letter, entity code, 'Z', checksum character. */
    private static final Pattern GSTIN = Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");

    /**
     * GST rates in use. The list changes when the government revises slabs. Update it here, and add a migration if a
     * stored rate is no longer valid.
     */
    public static final List<BigDecimal> ALLOWED_RATES = List.of(
            bd("0"), bd("0.1"), bd("0.25"), bd("1.5"), bd("3"), bd("5"), bd("12"), bd("18"), bd("28"));

    private GstRules() {
    }

    public static boolean isValidGstin(String gstin) {
        return gstin != null && GSTIN.matcher(gstin).matches();
    }

    /** The first two characters of a GSTIN are the state code of the registration. */
    public static boolean gstinMatchesState(String gstin, String stateCode) {
        return gstin.substring(0, 2).equals(stateCode);
    }

    public static boolean isAllowedRate(BigDecimal rate) {
        return rate != null && ALLOWED_RATES.stream().anyMatch(allowed -> allowed.compareTo(rate) == 0);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
