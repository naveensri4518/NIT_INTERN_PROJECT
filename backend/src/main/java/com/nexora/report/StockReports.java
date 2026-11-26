package com.nexora.report;

import static com.nexora.report.Report.Kind.DATETIME;
import static com.nexora.report.Report.Kind.MONEY;
import static com.nexora.report.Report.Kind.QUANTITY;
import static com.nexora.report.Report.Kind.TEXT;

import com.nexora.report.Report.Built;
import com.nexora.report.Report.Section;
import com.nexora.util.WeightedAverageCosting;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Stock summaries and the stock ledger. Quantities come from the stock_movements table, which is the source of every
 * balance in the system. The closing quantity of each item is checked against the balance endpoint in the tests.
 */
@Component
public class StockReports {

    private static final List<String> RECEIPT_TYPES =
            List.of("OPENING_STOCK", "PURCHASE_RECEIPT", "PRODUCTION_OUTPUT", "SALES_RETURN");
    private static final List<String> ISSUE_TYPES = List.of("PRODUCTION_ISSUE", "SALES_DISPATCH");

    private final JdbcTemplate jdbc;

    public StockReports(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The three kinds of item. column is the stock_movements foreign key for the kind. */
    enum Kind {
        RAW("raw_materials", "rm", "raw_material_id", "Raw material"),
        PACKAGING("packaging_materials", "pm", "packaging_material_id", "Packaging"),
        FINISHED("products", "p", "product_id", "Finished goods");

        final String table;
        final String alias;
        final String column;
        final String label;

        Kind(String table, String alias, String column, String label) {
            this.table = table;
            this.alias = alias;
            this.column = column;
            this.label = label;
        }
    }

    /** An item with its code, name and unit, and for materials the standard cost used before any stock is received. */
    record Item(Kind kind, long id, String code, String name, String unit, BigDecimal standardCost) {
    }

    List<Item> items(Kind kind) {
        String sql = switch (kind) {
            case RAW -> "SELECT rm.id, rm.code, rm.name, u.code AS unit, rm.standard_cost AS cost "
                    + "FROM raw_materials rm JOIN units_of_measure u ON u.id = rm.unit_id ORDER BY rm.code";
            case PACKAGING -> "SELECT pm.id, pm.code, pm.name, u.code AS unit, pm.standard_cost AS cost "
                    + "FROM packaging_materials pm JOIN units_of_measure u ON u.id = pm.unit_id ORDER BY pm.code";
            case FINISHED -> "SELECT p.id, p.sku AS code, p.name, u.code AS unit, NULL AS cost "
                    + "FROM products p JOIN units_of_measure u ON u.id = p.unit_id ORDER BY p.sku";
        };
        List<Item> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(sql)) {
            items.add(new Item(kind, ((Number) row.get("id")).longValue(), Db.text(row.get("code")),
                    Db.text(row.get("name")), Db.text(row.get("unit")), Db.decimalOrNull(row.get("cost"))));
        }
        return items;
    }

    // ----- Stock summaries -----------------------------------------------------

    Built stockSummary(Kind kind, ReportFilter f) {
        List<Item> items = items(kind);
        if (kind == Kind.FINISHED && f.productId() != null) {
            items = items.stream().filter(i -> i.id() == f.productId()).toList();
        }
        Map<Long, Balance> balances = balances(kind, f);
        Map<Long, BigDecimal> values = kind == Kind.FINISHED ? Map.of() : valuations(kind, f);

        boolean valued = kind != Kind.FINISHED;
        List<List<Object>> rows = new ArrayList<>();
        for (Item item : items) {
            Balance b = balances.getOrDefault(item.id(), new Balance());
            List<Object> row = new ArrayList<>(Arrays.asList(item.code(), item.name(), item.unit(),
                    b.opening, b.received, b.issued, b.wastage, b.adjustment, b.opening.add(b.period())));
            if (valued) {
                row.add(values.get(item.id()));
            }
            rows.add(row);
        }
        var columns = new ArrayList<>(Report.columns("Code", TEXT, "Name", TEXT, "Unit", TEXT, "Opening", QUANTITY,
                "Received", QUANTITY, "Issued", QUANTITY, "Wastage", QUANTITY, "Adjustments", QUANTITY,
                "Closing", QUANTITY));
        if (valued) {
            columns.add(new Report.Column("Value at closing", MONEY));
        }
        // Quantities of different units are not added together, so only the value column is totalled.
        List<Object> totals = null;
        if (valued) {
            totals = new ArrayList<>(Collections.nCopies(columns.size(), (Object) null));
            totals.set(0, "Total");
            BigDecimal value = BigDecimal.ZERO;
            for (List<Object> row : rows) {
                if (row.get(columns.size() - 1) instanceof BigDecimal v) {
                    value = value.add(v);
                }
            }
            totals.set(columns.size() - 1, value);
        }
        String note = valued
                ? "Value uses the weighted average cost of each item at the closing date. Items with no stock have no value."
                : "Finished goods are valued through the production runs that made them, so this summary shows quantities only.";
        return new Built(List.of(new Section(kind.label + " stock summary", note, columns, rows, totals)),
                List.of("Closing = opening + received + issued + wastage + adjustments, and equals the stock balance on the closing date."));
    }

    /** Quantities of one item by movement group, for the period and before it. */
    private static final class Balance {
        BigDecimal opening = BigDecimal.ZERO;
        BigDecimal received = BigDecimal.ZERO;
        BigDecimal issued = BigDecimal.ZERO;
        BigDecimal wastage = BigDecimal.ZERO;
        BigDecimal adjustment = BigDecimal.ZERO;

        BigDecimal period() {
            return received.add(issued).add(wastage).add(adjustment);
        }
    }

    private Map<Long, Balance> balances(Kind kind, ReportFilter f) {
        Map<Long, Balance> balances = new HashMap<>();
        String sql = """
                SELECT m.%s AS item_id, m.movement_type,
                       CASE WHEN m.recorded_at < ? THEN 'OPEN' ELSE 'PERIOD' END AS bucket,
                       SUM(m.quantity) AS qty
                FROM stock_movements m
                WHERE m.%s IS NOT NULL AND m.recorded_at < ?
                GROUP BY m.%s, m.movement_type, bucket
                """.formatted(kind.column, kind.column, kind.column);
        for (Map<String, Object> row : jdbc.queryForList(sql, f.startUtc(), f.endUtcExclusive())) {
            Balance b = balances.computeIfAbsent(((Number) row.get("item_id")).longValue(), k -> new Balance());
            BigDecimal qty = Db.money(row.get("qty"));
            String type = Db.text(row.get("movement_type"));
            if ("OPEN".equals(row.get("bucket"))) {
                b.opening = b.opening.add(qty);
                continue;
            }
            if (RECEIPT_TYPES.contains(type)) {
                b.received = b.received.add(qty);
            } else if (ISSUE_TYPES.contains(type)) {
                b.issued = b.issued.add(qty);
            } else if ("PRODUCTION_WASTAGE".equals(type)) {
                b.wastage = b.wastage.add(qty);
            } else {
                b.adjustment = b.adjustment.add(qty);
            }
        }
        return balances;
    }

    /** Value of each material at the end of the period, from the weighted average replayed over the ledger. */
    private Map<Long, BigDecimal> valuations(Kind kind, ReportFilter f) {
        Map<Long, Item> items = new HashMap<>();
        for (Item item : items(kind)) {
            items.put(item.id(), item);
        }
        Map<Long, WeightedAverageCosting> averages = new HashMap<>();
        String sql = """
                SELECT m.%s AS item_id, m.quantity, m.unit_cost
                FROM stock_movements m
                WHERE m.%s IS NOT NULL AND m.recorded_at < ?
                ORDER BY m.id
                """.formatted(kind.column, kind.column);
        for (Map<String, Object> row : jdbc.queryForList(sql, f.endUtcExclusive())) {
            long itemId = ((Number) row.get("item_id")).longValue();
            Item item = items.get(itemId);
            if (item == null) {
                continue;
            }
            WeightedAverageCosting average = averages.computeIfAbsent(itemId,
                    k -> new WeightedAverageCosting(item.standardCost() == null ? BigDecimal.ZERO : item.standardCost()));
            average.apply(Db.money(row.get("quantity")), Db.decimalOrNull(row.get("unit_cost")));
        }
        Map<Long, BigDecimal> values = new HashMap<>();
        averages.forEach((id, average) -> values.put(id, average.valueOnHand()));
        return values;
    }

    /** Total weighted average value of raw or packaging stock on the as-of date. Same valuation as the stock summary. */
    BigDecimal closingValue(Kind kind, LocalDate asOf) {
        return valuations(kind, new ReportFilter(null, asOf, null, null, null, null)).values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ----- Stock ledger --------------------------------------------------------

    /**
     * Every movement in the period, with the balance of its item after each row. Balances start from the first
     * movement, so the running balance is right even when the period starts later.
     */
    Built stockLedger(ReportFilter f) {
        Map<String, Item> items = new HashMap<>();
        for (Kind kind : Kind.values()) {
            for (Item item : items(kind)) {
                items.put(key(kind, item.id()), item);
            }
        }
        Instant start = f.start().atStartOfDay(ReportFilter.BUSINESS_ZONE).toInstant();
        Map<String, BigDecimal> running = new HashMap<>();
        List<List<Object>> rows = new ArrayList<>();

        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT m.id, DATE_FORMAT(m.recorded_at, '%Y-%m-%d %H:%i:%s') AS recorded_utc, m.quantity,
                       m.movement_type, m.source_document_no, m.unit_cost, m.raw_material_id,
                       m.packaging_material_id, m.product_id, u.username
                FROM stock_movements m
                JOIN users u ON u.id = m.recorded_by
                WHERE m.recorded_at < ?
                ORDER BY m.id
                """, f.endUtcExclusive())) {
            Kind kind;
            Long itemId;
            if (row.get("raw_material_id") != null) {
                kind = Kind.RAW;
                itemId = ((Number) row.get("raw_material_id")).longValue();
            } else if (row.get("packaging_material_id") != null) {
                kind = Kind.PACKAGING;
                itemId = ((Number) row.get("packaging_material_id")).longValue();
            } else {
                kind = Kind.FINISHED;
                itemId = ((Number) row.get("product_id")).longValue();
            }
            String itemKey = key(kind, itemId);
            BigDecimal qty = Db.money(row.get("quantity"));
            BigDecimal balance = running.getOrDefault(itemKey, BigDecimal.ZERO).add(qty);
            running.put(itemKey, balance);

            LocalDateTime recordedUtc = Db.utcTime(row.get("recorded_utc"));
            Instant recorded = recordedUtc.toInstant(ZoneOffset.UTC);
            String movementType = Db.text(row.get("movement_type"));
            if (recorded.isBefore(start)) {
                continue;
            }
            if (f.transactionType() != null && !f.transactionType().equals(movementType)) {
                continue;
            }
            if (f.productId() != null && (kind != Kind.FINISHED || !itemId.equals(f.productId()))) {
                continue;
            }
            Item item = items.get(itemKey);
            rows.add(Arrays.asList(Db.businessTime(row.get("recorded_utc")), kind.label,
                    item == null ? "" : item.code(), item == null ? "" : item.name(),
                    item == null ? "" : item.unit(), Db.text(row.get("source_document_no")), movementType,
                    qty.signum() > 0 ? qty : BigDecimal.ZERO, qty.signum() < 0 ? qty.negate() : BigDecimal.ZERO,
                    balance, Db.decimalOrNull(row.get("unit_cost")), Db.text(row.get("username"))));
        }

        var columns = Report.columns("Recorded (IST)", DATETIME, "Item type", TEXT, "Code", TEXT, "Name", TEXT,
                "Unit", TEXT, "Document", TEXT, "Movement", TEXT, "In", QUANTITY, "Out", QUANTITY,
                "Balance after", QUANTITY, "Unit cost", MONEY, "Recorded by", TEXT);
        Section section = new Section("Stock ledger",
                "Balance after is the item's balance once the row is posted. Quantities are in each item's stock unit.",
                columns, rows, null);
        return new Built(List.of(section), List.of());
    }

    private static String key(Kind kind, long id) {
        return kind + ":" + id;
    }
}
