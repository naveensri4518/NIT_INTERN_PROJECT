package com.nexora.report;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A report as data: titled sections of rows. Every figure is computed from database rows at request time, and the
 * same document is returned as JSON or exported to CSV, Excel or PDF.
 *
 * <p>Cell values are String, LocalDate, Instant-formatted String, Long (counts), or BigDecimal (money, quantities and
 * percentages). A null cell is shown as a dash.
 */
public final class Report {

    private Report() {
    }

    /** How a column is formatted and whether it can be totalled. */
    public enum Kind {
        TEXT, INTEGER, QUANTITY, MONEY, PERCENT, DATE, DATETIME
    }

    public record Column(String label, Kind kind) {
    }

    /**
     * One table. totals has one entry per column, or is null when the section has no total row. note explains how the
     * section is computed.
     */
    public record Section(String title, String note, List<Column> columns, List<List<Object>> rows, List<Object> totals) {
    }

    /**
     * A whole report. filters lists the filters applied, so an export shows what it covers. notes carry the
     * limitations and the mapping to GST return tables.
     */
    public record Document(String id, String title, String description, Map<String, String> filters,
                           List<Section> sections, List<String> notes, Instant generatedAt) {
    }

    /** What a builder returns: the sections of a report and the notes that go with them. */
    public record Built(List<Section> sections, List<String> notes) {
    }

    /** Sums the given columns of the rows. The first column of the total row holds the word "Total". */
    static List<Object> totals(List<Column> columns, List<List<Object>> rows, int... sumColumns) {
        List<Object> totals = new ArrayList<>();
        for (int i = 0; i < columns.size(); i++) {
            totals.add(null);
        }
        totals.set(0, "Total");
        for (int column : sumColumns) {
            BigDecimal sum = BigDecimal.ZERO;
            for (List<Object> row : rows) {
                Object value = row.get(column);
                if (value instanceof Number number) {
                    sum = sum.add(new BigDecimal(number.toString()));
                }
            }
            totals.set(column, sum);
        }
        return totals;
    }

    static List<Column> columns(Object... labelsAndKinds) {
        List<Column> columns = new ArrayList<>();
        for (int i = 0; i < labelsAndKinds.length; i += 2) {
            columns.add(new Column((String) labelsAndKinds[i], (Kind) labelsAndKinds[i + 1]));
        }
        return columns;
    }
}
