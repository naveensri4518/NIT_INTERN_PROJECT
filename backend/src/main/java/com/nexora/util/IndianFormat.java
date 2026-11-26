package com.nexora.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Numbers with Indian digit grouping, for example 1,25,000.00. Used on printed documents and PDF exports. */
public final class IndianFormat {

    private IndianFormat() {
    }

    /** Money: two decimal places. */
    public static String money(BigDecimal amount) {
        return decimal(amount, 2);
    }

    /** A number with the given number of decimal places, rounded half up. Zero places gives a whole number. */
    public static String decimal(BigDecimal amount, int places) {
        BigDecimal rounded = amount.setScale(places, RoundingMode.HALF_UP);
        String sign = rounded.signum() < 0 ? "-" : "";
        String plain = rounded.abs().toPlainString();
        int point = plain.indexOf('.');
        String whole = point < 0 ? plain : plain.substring(0, point);
        String fraction = point < 0 ? "" : plain.substring(point);
        return sign + group(whole) + fraction;
    }

    private static String group(String digits) {
        if (digits.length() <= 3) {
            return digits;
        }
        String last3 = digits.substring(digits.length() - 3);
        String rest = digits.substring(0, digits.length() - 3);
        StringBuilder out = new StringBuilder();
        int first = rest.length() % 2 == 0 ? 2 : 1;
        out.append(rest, 0, Math.min(first, rest.length()));
        for (int i = first; i < rest.length(); i += 2) {
            out.append(',').append(rest, i, i + 2);
        }
        return out.append(',').append(last3).toString();
    }
}
