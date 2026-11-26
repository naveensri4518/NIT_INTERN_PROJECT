package com.nexora.report;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** Conversions from JDBC values to the types the report builders use. */
final class Db {

    private static final DateTimeFormatter TIMESTAMP_IN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TIMESTAMP_OUT = DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm");

    private Db() {
    }

    static BigDecimal money(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    /** Nullable decimal: null stays null, so an unknown value is not shown as zero. */
    static BigDecimal decimalOrNull(Object value) {
        return value == null ? null : money(value);
    }

    /** A boolean column, read as a Boolean or as 0 and 1 depending on the column type. */
    static boolean flag(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        return value != null && ((Number) value).intValue() != 0;
    }

    static long count(Object value) {
        return value == null ? 0L : ((Number) value).longValue();
    }

    static String text(Object value) {
        return value == null ? null : value.toString();
    }

    static LocalDate date(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        return LocalDate.parse(value.toString().substring(0, 10));
    }

    /**
     * A DATETIME read as text in UTC (DATE_FORMAT in the query), shown as the business time in IST. Reading it as text
     * keeps the JDBC driver's time zone out of the calculation.
     */
    static String businessTime(Object utcText) {
        if (utcText == null) {
            return null;
        }
        LocalDateTime utc = LocalDateTime.parse(utcText.toString(), TIMESTAMP_IN);
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(ReportFilter.BUSINESS_ZONE).toLocalDateTime()
                .format(TIMESTAMP_OUT);
    }

    static LocalDateTime utcTime(Object utcText) {
        return utcText == null ? null : LocalDateTime.parse(utcText.toString(), TIMESTAMP_IN);
    }

    static String value(Map<String, Object> row, String column) {
        return text(row.get(column));
    }
}
