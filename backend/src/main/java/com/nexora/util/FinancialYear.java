package com.nexora.util;

import java.time.LocalDate;

/**
 * Indian financial year, 1 April to 31 March. The label is "2026-27" for every date from 1 April 2026 to 31 March 2027.
 */
public final class FinancialYear {

    private FinancialYear() {
    }

    public static String of(LocalDate date) {
        int startYear = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        return startYear + "-" + String.format("%02d", (startYear + 1) % 100);
    }
}