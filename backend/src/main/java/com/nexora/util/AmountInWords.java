package com.nexora.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Indian-style amount in words, for example 7875 → "Seven Thousand Eight Hundred Seventy Five Rupees Only". */
public final class AmountInWords {

    private static final String[] ONES = {"", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen"};
    private static final String[] TENS = {"", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"};

    private AmountInWords() {
    }

    public static String rupees(BigDecimal amount) {
        BigDecimal rounded = amount.setScale(2, RoundingMode.HALF_UP).abs();
        long rupees = rounded.longValue();
        int paise = rounded.subtract(BigDecimal.valueOf(rupees)).movePointRight(2).intValue();
        StringBuilder text = new StringBuilder();
        text.append(rupees == 0 ? "Zero" : words(rupees)).append(" Rupee").append(rupees == 1 ? "" : "s");
        if (paise > 0) {
            text.append(" and ").append(words(paise)).append(" Paise");
        }
        return text.append(" Only").toString();
    }

    /** Words for a non-negative number below 100 crore. Indian grouping: crore, lakh, thousand, hundred. */
    static String words(long n) {
        if (n == 0) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        appendGroup(out, n / 10_000_000, "Crore");
        appendGroup(out, (n / 100_000) % 100, "Lakh");
        appendGroup(out, (n / 1_000) % 100, "Thousand");
        long rest = n % 1_000;
        if (rest >= 100) {
            out.append(ONES[(int) (rest / 100)]).append(" Hundred ");
            rest %= 100;
        }
        if (rest > 0) {
            out.append(twoDigits((int) rest)).append(' ');
        }
        return out.toString().trim();
    }

    private static void appendGroup(StringBuilder out, long value, String unit) {
        if (value > 0) {
            out.append(twoDigits((int) value)).append(' ').append(unit).append(' ');
        }
    }

    private static String twoDigits(int n) {
        if (n < 20) {
            return ONES[n];
        }
        return (TENS[n / 10] + (n % 10 == 0 ? "" : " " + ONES[n % 10])).trim();
    }
}