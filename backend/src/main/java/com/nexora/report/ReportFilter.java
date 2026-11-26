package com.nexora.report;

import com.nexora.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Filters for a report. Each report uses the subset that applies to it (see {@link ReportType}). A null value means
 * the filter is not set.
 *
 * <p>Dates are business days in Asia/Kolkata. A day covers the timestamps from its start to the start of the next day,
 * converted to UTC, because the database stores timestamps in UTC.
 */
public record ReportFilter(LocalDate from, LocalDate to, Long customerId, Long productId, Long supplierId,
                           String transactionType) {

    /** Business time zone for every date filter. */
    public static final java.time.ZoneId BUSINESS_ZONE = java.time.ZoneId.of("Asia/Kolkata");

    /** Earliest date a range can start from when no start is given. */
    public static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);

    private static final DateTimeFormatter UTC_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS", Locale.ROOT);

    public ReportFilter {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessRuleException("The start date is after the end date.");
        }
        transactionType = transactionType == null || transactionType.isBlank()
                ? null : transactionType.trim().toUpperCase(Locale.ROOT);
    }

    /** First day of the range. */
    public LocalDate start() {
        return from == null ? EARLIEST : from;
    }

    /** Last day of the range, or the as-of date for balance reports. Defaults to today in IST. */
    public LocalDate end() {
        return to == null ? LocalDate.now(BUSINESS_ZONE) : to;
    }

    /** Start of the range as a UTC timestamp string, inclusive. */
    public String startUtc() {
        return utcStart(start());
    }

    /** End of the range as a UTC timestamp string, exclusive. */
    public String endUtcExclusive() {
        return utcStart(end().plusDays(1));
    }

    /** Timestamp of the start of a business day, as a UTC string for comparison with DATETIME columns. */
    static String utcStart(LocalDate day) {
        Instant instant = day.atStartOfDay(BUSINESS_ZONE).toInstant();
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).format(UTC_TIMESTAMP);
    }

    /** Filters that were set, in a fixed order, for the report header and exports. */
    public Map<String, String> describe(ReportType type) {
        Map<String, String> described = new LinkedHashMap<>();
        if (type.filters().contains(ReportType.FilterKind.DATE_RANGE)) {
            described.put("Period", start() + " to " + end());
        }
        if (type.filters().contains(ReportType.FilterKind.AS_OF)) {
            described.put("As of", end().toString());
        }
        if (customerId != null && type.filters().contains(ReportType.FilterKind.CUSTOMER)) {
            described.put("Customer ID", customerId.toString());
        }
        if (productId != null && type.filters().contains(ReportType.FilterKind.PRODUCT)) {
            described.put("Product ID", productId.toString());
        }
        if (supplierId != null && type.filters().contains(ReportType.FilterKind.SUPPLIER)) {
            described.put("Supplier ID", supplierId.toString());
        }
        if (transactionType != null && type.filters().contains(ReportType.FilterKind.TRANSACTION_TYPE)) {
            described.put("Transaction type", transactionType);
        }
        return described;
    }

    /** Money formatting helper shared by report builders. */
    static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
