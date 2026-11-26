package com.nexora.report;

import static com.nexora.report.Report.Kind.DATE;
import static com.nexora.report.Report.Kind.INTEGER;
import static com.nexora.report.Report.Kind.MONEY;
import static com.nexora.report.Report.Kind.PERCENT;
import static com.nexora.report.Report.Kind.QUANTITY;
import static com.nexora.report.Report.Kind.TEXT;

import com.nexora.report.Report.Built;
import com.nexora.report.Report.Section;
import com.nexora.util.ProductCosting;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Production reports: runs, planned against actual material, yield and wastage, and cost per packet. Only completed
 * runs are included, since a run's stock and cost are posted at completion.
 */
@Component
public class ProductionReports {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Joins a run to its product. Every production query starts from this. */
    private static final String RUNS_FROM = """
            FROM production_runs r
            JOIN boms b ON b.id = r.bom_id
            JOIN products p ON p.id = b.product_id
            WHERE r.status = 'COMPLETED' AND r.run_date BETWEEN ? AND ?
              AND (? IS NULL OR b.product_id = ?)
            """;

    private final JdbcTemplate jdbc;

    public ProductionReports(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private List<Object> runParams(ReportFilter f) {
        return Arrays.asList(f.start(), f.end(), f.productId(), f.productId());
    }

    // ----- Production report ---------------------------------------------------

    Built productionReport(ReportFilter f) {
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT r.run_no, r.run_date, p.sku, p.name, r.supervisor_name, r.batch_count,
                       r.expected_output, r.produced_quantity, r.yield_variance_pct, r.flagged
                """ + RUNS_FROM + "ORDER BY r.run_date, r.id", runParams(f).toArray())) {
            rows.add(Arrays.asList(Db.text(row.get("run_no")), Db.date(row.get("run_date")), Db.text(row.get("sku")),
                    Db.text(row.get("name")), Db.text(row.get("supervisor_name")), Db.money(row.get("batch_count")),
                    Db.money(row.get("expected_output")), Db.money(row.get("produced_quantity")),
                    Db.decimalOrNull(row.get("yield_variance_pct")), Db.flag(row.get("flagged")) ? "Yes" : "No"));
        }
        var columns = Report.columns("Run", TEXT, "Date", DATE, "SKU", TEXT, "Product", TEXT, "Supervisor", TEXT,
                "Batches", QUANTITY, "Expected output", QUANTITY, "Good output", QUANTITY,
                "Yield variance %", PERCENT, "Flagged", TEXT);
        Section section = new Section("Completed production runs",
                "Yield variance is good output against expected output. Flagged runs exceeded a tolerance.",
                columns, rows, Report.totals(columns, rows, 5, 6, 7));
        return new Built(List.of(section), List.of());
    }

    // ----- Planned versus actual consumption -----------------------------------

    /** One run line with its planned and actual quantities. */
    record Consumption(LocalDate runDate, String runNo, String sku, String type, String code, String name,
                       String unit, BigDecimal planned, BigDecimal issued, BigDecimal damaged,
                       Boolean alert) {
    }

    List<Consumption> consumption(ReportFilter f) {
        List<Consumption> lines = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT r.run_date, r.run_no, p.sku, l.planned_quantity, l.actual_issued_quantity,
                       l.damaged_quantity, l.consumption_alert, u.code AS unit,
                       CASE WHEN l.raw_material_id IS NOT NULL THEN 'RAW_MATERIAL' ELSE 'PACKAGING_MATERIAL' END AS type,
                       COALESCE(rm.code, pm.code) AS code, COALESCE(rm.name, pm.name) AS name
                FROM production_run_lines l
                JOIN production_runs r ON r.id = l.production_run_id
                JOIN boms b ON b.id = r.bom_id
                JOIN products p ON p.id = b.product_id
                JOIN units_of_measure u ON u.id = l.unit_id
                LEFT JOIN raw_materials rm ON rm.id = l.raw_material_id
                LEFT JOIN packaging_materials pm ON pm.id = l.packaging_material_id
                WHERE r.status = 'COMPLETED' AND r.run_date BETWEEN ? AND ?
                  AND (? IS NULL OR b.product_id = ?)
                  AND (? IS NULL OR (CASE WHEN l.raw_material_id IS NOT NULL THEN 'RAW_MATERIAL'
                                           ELSE 'PACKAGING_MATERIAL' END) = ?)
                ORDER BY r.run_date, r.id, l.id
                """, f.start(), f.end(), f.productId(), f.productId(), f.transactionType(), f.transactionType())) {
            lines.add(new Consumption(Db.date(row.get("run_date")), Db.text(row.get("run_no")), Db.text(row.get("sku")),
                    Db.text(row.get("type")), Db.text(row.get("code")), Db.text(row.get("name")),
                    Db.text(row.get("unit")), Db.money(row.get("planned_quantity")),
                    Db.money(row.get("actual_issued_quantity")), Db.money(row.get("damaged_quantity")),
                    Db.flag(row.get("consumption_alert"))));
        }
        return lines;
    }

    Built plannedVersusActual(ReportFilter f) {
        List<Consumption> lines = consumption(f);
        List<List<Object>> rows = new ArrayList<>();
        for (Consumption c : lines) {
            BigDecimal variance = c.issued().subtract(c.planned());
            rows.add(Arrays.asList(c.runNo(), c.runDate(), c.sku(), c.code(), c.name(), c.unit(), c.planned(),
                    c.issued(), variance, percent(variance, c.planned()), c.alert() ? "Yes" : "No"));
        }
        var columns = Report.columns("Run", TEXT, "Date", DATE, "Product", TEXT, "Code", TEXT, "Material", TEXT,
                "Unit", TEXT, "Planned", QUANTITY, "Actual issued", QUANTITY, "Variance", QUANTITY,
                "Variance %", PERCENT, "Alert", TEXT);
        Section byRun = new Section("Planned and actual by run",
                "Planned is the BOM quantity for the batch count, including wastage allowance. Variance is actual issued less planned.",
                columns, rows, Report.totals(columns, rows, 6, 7, 8));

        // Totals by material across all the runs in the period.
        Map<String, Material> byMaterial = new LinkedHashMap<>();
        for (Consumption c : lines) {
            byMaterial.computeIfAbsent(c.code(), k -> new Material(c.code(), c.name(), c.unit()))
                    .add(c.planned(), c.issued());
        }
        List<List<Object>> materialRows = new ArrayList<>();
        for (Material m : byMaterial.values()) {
            BigDecimal variance = m.issued.subtract(m.planned);
            materialRows.add(Arrays.asList(m.code, m.name, m.unit, m.planned, m.issued, variance,
                    percent(variance, m.planned)));
        }
        var materialColumns = Report.columns("Code", TEXT, "Material", TEXT, "Unit", TEXT, "Planned", QUANTITY,
                "Actual issued", QUANTITY, "Variance", QUANTITY, "Variance %", PERCENT);
        Section byMaterialSection = new Section("Planned and actual by material", null, materialColumns,
                materialRows, Report.totals(materialColumns, materialRows, 3, 4, 5));
        return new Built(List.of(byRun, byMaterialSection), List.of());
    }

    private static final class Material {
        final String code;
        final String name;
        final String unit;
        BigDecimal planned = BigDecimal.ZERO;
        BigDecimal issued = BigDecimal.ZERO;

        Material(String code, String name, String unit) {
            this.code = code;
            this.name = name;
            this.unit = unit;
        }

        void add(BigDecimal p, BigDecimal i) {
            planned = planned.add(p);
            issued = issued.add(i);
        }
    }

    // ----- Yield and wastage ---------------------------------------------------

    Built yieldAndWastage(ReportFilter f) {
        List<List<Object>> productRows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.sku, p.name, COUNT(*) AS runs, SUM(r.expected_output) AS expected,
                       SUM(r.produced_quantity) AS good
                """ + RUNS_FROM + "GROUP BY p.id, p.sku, p.name ORDER BY p.sku", runParams(f).toArray())) {
            BigDecimal expected = Db.money(row.get("expected"));
            BigDecimal good = Db.money(row.get("good"));
            productRows.add(Arrays.asList(Db.text(row.get("sku")), Db.text(row.get("name")), Db.count(row.get("runs")),
                    expected, good, percent(good, expected)));
        }
        var productColumns = Report.columns("SKU", TEXT, "Product", TEXT, "Runs", INTEGER, "Expected output", QUANTITY,
                "Good output", QUANTITY, "Yield %", PERCENT);
        Section yield = new Section("Yield by product",
                "Yield % is good output as a share of expected output. Expected output is the BOM batch output times the batch count.",
                productColumns, productRows, Report.totals(productColumns, productRows, 2, 3, 4));

        Map<String, Material> byMaterial = new LinkedHashMap<>();
        Map<String, BigDecimal> damaged = new LinkedHashMap<>();
        for (Consumption c : consumption(f)) {
            byMaterial.computeIfAbsent(c.code(), k -> new Material(c.code(), c.name(), c.unit())).add(c.planned(), c.issued());
            damaged.merge(c.code(), c.damaged(), BigDecimal::add);
        }
        List<List<Object>> materialRows = new ArrayList<>();
        for (Material m : byMaterial.values()) {
            BigDecimal wasted = damaged.getOrDefault(m.code, BigDecimal.ZERO);
            materialRows.add(Arrays.asList(m.code, m.name, m.unit, m.issued, wasted, percent(wasted, m.issued)));
        }
        var materialColumns = Report.columns("Code", TEXT, "Material", TEXT, "Unit", TEXT, "Actual issued", QUANTITY,
                "Damaged", QUANTITY, "Wastage %", PERCENT);
        Section wastage = new Section("Wastage by material",
                "Damaged units are part of the issued quantity. Wastage % is damaged as a share of the issued quantity.",
                materialColumns, materialRows, Report.totals(materialColumns, materialRows, 3, 4));
        return new Built(List.of(yield, wastage), List.of());
    }

    // ----- Cost per packet -----------------------------------------------------

    Built costPerPacket(ReportFilter f) {
        List<List<Object>> rows = new ArrayList<>();
        Map<String, ProductCost> byProduct = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT r.run_no, r.run_date, p.sku, p.name, r.produced_quantity, r.raw_material_cost,
                       r.packaging_cost, (r.labour_expense + r.gas_power_expense + r.electricity_expense
                                          + r.other_overhead_expense) AS overheads,
                       r.total_run_cost, r.cost_per_packet, r.selling_price_snapshot, r.costing_method
                """ + RUNS_FROM + "ORDER BY r.run_date, r.id", runParams(f).toArray())) {
            boolean costed = row.get("total_run_cost") != null;
            BigDecimal good = Db.money(row.get("produced_quantity"));
            BigDecimal price = Db.decimalOrNull(row.get("selling_price_snapshot"));
            BigDecimal perPacket = Db.decimalOrNull(row.get("cost_per_packet"));
            BigDecimal margin = costed ? ProductCosting.marginPercent(price, perPacket) : null;
            rows.add(Arrays.asList(Db.text(row.get("run_no")), Db.date(row.get("run_date")), Db.text(row.get("sku")),
                    Db.text(row.get("name")), good, costed ? Db.money(row.get("raw_material_cost")) : null,
                    costed ? Db.money(row.get("packaging_cost")) : null,
                    costed ? Db.money(row.get("overheads")) : null,
                    costed ? Db.money(row.get("total_run_cost")) : null, perPacket, price, margin,
                    costed ? Db.text(row.get("costing_method")) : "Not costed"));
            if (costed) {
                byProduct.computeIfAbsent(Db.text(row.get("sku")), k -> new ProductCost(Db.text(row.get("name"))))
                        .add(Db.money(row.get("total_run_cost")), good, price);
            }
        }
        var runColumns = Report.columns("Run", TEXT, "Date", DATE, "SKU", TEXT, "Product", TEXT, "Good packets", QUANTITY,
                "Raw materials", MONEY, "Packaging", MONEY, "Overheads", MONEY, "Total run cost", MONEY,
                "Cost per packet", MONEY, "Selling price", MONEY, "Margin %", PERCENT, "Costing method", TEXT);
        Section runs = new Section("Run cost",
                "Figures come from the cost stored when each run was completed. Runs not costed show no cost.",
                runColumns, rows, Report.totals(runColumns, rows, 4, 5, 6, 7, 8));

        List<List<Object>> productRows = new ArrayList<>();
        for (Map.Entry<String, ProductCost> entry : byProduct.entrySet()) {
            ProductCost c = entry.getValue();
            BigDecimal perPacket = ProductCost.perPacket(c);
            BigDecimal margin = c.revenue.subtract(c.cost);
            productRows.add(Arrays.asList(entry.getKey(), c.name, c.runs, c.good, c.cost, perPacket, c.revenue, margin,
                    c.revenue.signum() == 0 ? null : margin.multiply(HUNDRED).divide(c.revenue, 2, RoundingMode.HALF_UP)));
        }
        var productColumns = Report.columns("SKU", TEXT, "Product", TEXT, "Costed runs", INTEGER, "Good packets", QUANTITY,
                "Total run cost", MONEY, "Cost per packet", MONEY, "Revenue at stored prices", MONEY,
                "Estimated margin", MONEY, "Margin %", PERCENT);
        Section products = new Section("Cost per packet by product",
                "Cost per packet is total cost over good packets. Revenue uses the selling price stored on each run.",
                productColumns, productRows, Report.totals(productColumns, productRows, 2, 3, 4, 6, 7));
        return new Built(List.of(runs, products), List.of());
    }

    private static final class ProductCost {
        final String name;
        long runs;
        BigDecimal good = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        BigDecimal revenue = BigDecimal.ZERO;

        ProductCost(String name) {
            this.name = name;
        }

        void add(BigDecimal totalCost, BigDecimal goodPackets, BigDecimal price) {
            runs++;
            cost = cost.add(totalCost);
            good = good.add(goodPackets);
            if (price != null) {
                revenue = revenue.add(price.multiply(goodPackets));
            }
        }

        static BigDecimal perPacket(ProductCost c) {
            return ProductCosting.costPerPacket(c.cost, c.good);
        }
    }

    /** Percent of a base, two decimals. Null when the base is zero. */
    static BigDecimal percent(BigDecimal part, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return null;
        }
        return part.multiply(HUNDRED).divide(base, 2, RoundingMode.HALF_UP);
    }
}
