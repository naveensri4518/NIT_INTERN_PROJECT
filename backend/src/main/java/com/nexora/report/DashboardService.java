package com.nexora.report;

import com.nexora.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owner dashboard. Each figure is one aggregated query, or a figure from the same calculation the reports use:
 * outstanding balances from {@link SalesReports}, stock value from {@link StockReports}. Nothing is estimated.
 *
 * <p>The period (default: the current month to today) drives the period cards and the period charts. The monthly
 * charts always cover the twelve months that end on the period's end date. Today's orders and today's production
 * always use today's date, whatever period is chosen.
 */
@Service
public class DashboardService {

    private static final int TOP = 10;
    private static final int TREND_MONTHS = 12;

    private final JdbcTemplate jdbc;
    private final SalesReports sales;
    private final StockReports stock;

    public DashboardService(JdbcTemplate jdbc, SalesReports sales, StockReports stock) {
        this.jdbc = jdbc;
        this.sales = sales;
        this.stock = stock;
    }

    // ----- Response model -------------------------------------------------------

    public record Dashboard(LocalDate today, LocalDate from, LocalDate to, Cards cards, Charts charts, Alerts alerts) {
    }

    public record Cards(TodaysOrders todaysOrders, Sales sales, Outstanding outstanding, StockValue stockValue,
                        FinishedGoods finishedGoods, TodaysProduction todaysProduction, long varianceAlerts,
                        long lowStockAlerts) {
    }

    public record TodaysOrders(long count, BigDecimal value, long awaitingApproval) {
    }

    /** Net sales are invoices in the period less credit notes dated in the period. */
    public record Sales(BigDecimal invoiced, BigDecimal credited, BigDecimal net) {
    }

    public record Outstanding(BigDecimal total, BigDecimal overdue, long customersWithBalance) {
    }

    public record StockValue(BigDecimal raw, BigDecimal packaging) {
    }

    /** units is the total finished stock. productsShort counts products with less stock than open order demand. */
    public record FinishedGoods(BigDecimal units, long productsWithStock, long productsShort) {
    }

    public record TodaysProduction(long runsOpen, long runsCompleted, BigDecimal expectedOutput,
                                   BigDecimal goodOutput) {
    }

    public record Charts(List<MonthPoint> monthlySales, List<ProductPoint> productSales,
                         List<MonthPoint> productionOutput, List<MaterialPoint> materialConsumption,
                         List<RevenueCostPoint> revenueVsCost, List<AgeingPoint> receivablesAgeing) {
    }

    /** month is yyyy-MM. */
    public record MonthPoint(String month, BigDecimal invoiced, BigDecimal credited, BigDecimal net,
                             BigDecimal expected, BigDecimal good) {
    }

    public record ProductPoint(String sku, String name, BigDecimal quantity, BigDecimal value) {
    }

    public record MaterialPoint(String name, String unit, BigDecimal quantity, BigDecimal cost) {
    }

    public record RevenueCostPoint(String month, BigDecimal revenue, BigDecimal productionCost) {
    }

    public record AgeingPoint(String bucket, BigDecimal amount, long invoices) {
    }

    public record Alerts(AlertGroup<StockAlert> lowStock, AlertGroup<FinishedAlert> insufficientFinishedGoods,
                         AlertGroup<RunAlert> yieldVariance, AlertGroup<ConsumptionAlert> excessConsumption,
                         AlertGroup<PendingOrder> pendingOrders, AlertGroup<OverdueCustomer> outstandingPayments) {
    }

    /** count is the number of items in the alert, and items holds the largest or most recent few. */
    public record AlertGroup<T>(long count, List<T> items) {
    }

    public record StockAlert(String kind, String code, String name, String unit, BigDecimal balance,
                             BigDecimal reorderLevel) {
    }

    public record FinishedAlert(String sku, String name, String unit, BigDecimal balance, BigDecimal openDemand) {
    }

    public record RunAlert(String runNo, LocalDate runDate, String sku, BigDecimal expectedOutput,
                           BigDecimal goodOutput, BigDecimal yieldVariancePct) {
    }

    public record ConsumptionAlert(String runNo, LocalDate runDate, String sku, String material, String unit,
                                   BigDecimal planned, BigDecimal actual, BigDecimal variancePct) {
    }

    public record PendingOrder(String orderNo, String customer, LocalDate orderDate, BigDecimal value) {
    }

    public record OverdueCustomer(String customer, BigDecimal overdue, BigDecimal outstanding, long maxDaysOverdue) {
    }

    // ----- Build ---------------------------------------------------------------

    @Transactional(readOnly = true)
    public Dashboard build(LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(ReportFilter.BUSINESS_ZONE);
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw new BusinessRuleException("The start date is after the end date.");
        }
        ReportFilter period = new ReportFilter(start, end, null, null, null, null);
        ReportFilter asOf = new ReportFilter(null, end, null, null, null, null);
        LocalDate trendStart = end.withDayOfMonth(1).minusMonths(TREND_MONTHS - 1);
        ReportFilter trend = new ReportFilter(trendStart, end, null, null, null, null);

        List<FinishedAlert> finished = finishedGoodsRows();
        List<StockAlert> lowStock = lowStockRows();
        List<SalesReports.OpenInvoice> open = sales.openInvoices(asOf);
        List<MonthPoint> monthly = monthlySales(trend);
        List<MonthPoint> production = productionByMonth(trend);
        List<RevenueCostPoint> revenueVsCost = revenueVsCost(trend, monthly);

        Cards cards = new Cards(
                todaysOrders(today),
                periodSales(period),
                outstanding(open),
                new StockValue(stock.closingValue(StockReports.Kind.RAW, end),
                        stock.closingValue(StockReports.Kind.PACKAGING, end)),
                finishedSummary(finished),
                todaysProduction(today),
                varianceCount(period),
                lowStock.size());

        Charts charts = new Charts(monthly, productSales(period), production, materialConsumption(period),
                revenueVsCost, ageing(open));

        Alerts alerts = new Alerts(
                new AlertGroup<>(lowStock.size(), lowStock.stream().limit(TOP).toList()),
                insufficientFinished(finished),
                yieldAlerts(period),
                consumptionAlerts(period),
                pendingOrders(),
                overdueCustomers(open));

        return new Dashboard(today, start, end, cards, charts, alerts);
    }

    // ----- Cards ---------------------------------------------------------------

    private TodaysOrders todaysOrders(LocalDate today) {
        // Orders taken today, excluding drafts and rejected orders.
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT COUNT(*) AS cnt, COALESCE(SUM(grand_total), 0) AS value
                FROM sales_orders
                WHERE order_date = ? AND status NOT IN ('DRAFT', 'REJECTED')
                """, today);
        long awaiting = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sales_orders WHERE status = 'SUBMITTED'", Long.class);
        return new TodaysOrders(Db.count(row.get("cnt")), Db.money(row.get("value")), awaiting);
    }

    private Sales periodSales(ReportFilter period) {
        BigDecimal invoiced = Db.money(jdbc.queryForObject("""
                SELECT COALESCE(SUM(grand_total), 0) FROM invoices
                WHERE status <> 'CANCELLED' AND invoice_date BETWEEN ? AND ?
                """, BigDecimal.class, period.start(), period.end()));
        BigDecimal credited = Db.money(jdbc.queryForObject("""
                SELECT COALESCE(SUM(grand_total), 0) FROM credit_notes
                WHERE credit_note_date BETWEEN ? AND ?
                """, BigDecimal.class, period.start(), period.end()));
        return new Sales(invoiced, credited, invoiced.subtract(credited));
    }

    private static Outstanding outstanding(List<SalesReports.OpenInvoice> open) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        java.util.Set<Long> customers = new java.util.HashSet<>();
        for (SalesReports.OpenInvoice invoice : open) {
            total = total.add(invoice.outstanding());
            if (invoice.daysPastDue() > 0) {
                overdue = overdue.add(invoice.outstanding());
            }
            customers.add(invoice.customerId());
        }
        return new Outstanding(total, overdue, customers.size());
    }

    private TodaysProduction todaysProduction(LocalDate today) {
        long open = 0;
        long completed = 0;
        BigDecimal expected = BigDecimal.ZERO;
        BigDecimal good = BigDecimal.ZERO;
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT status, COUNT(*) AS cnt, COALESCE(SUM(expected_output), 0) AS expected,
                       COALESCE(SUM(produced_quantity), 0) AS good
                FROM production_runs
                WHERE run_date = ? AND status <> 'CANCELLED'
                GROUP BY status
                """, today)) {
            if ("COMPLETED".equals(row.get("status"))) {
                completed += Db.count(row.get("cnt"));
                good = good.add(Db.money(row.get("good")));
            } else {
                open += Db.count(row.get("cnt"));
            }
            expected = expected.add(Db.money(row.get("expected")));
        }
        return new TodaysProduction(open, completed, expected, good);
    }

    private long varianceCount(ReportFilter period) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM production_runs
                WHERE status = 'COMPLETED' AND flagged = 1 AND run_date BETWEEN ? AND ?
                """, Long.class, period.start(), period.end());
    }

    private static FinishedGoods finishedSummary(List<FinishedAlert> finished) {
        BigDecimal units = BigDecimal.ZERO;
        long withStock = 0;
        long short_ = 0;
        for (FinishedAlert f : finished) {
            units = units.add(f.balance());
            if (f.balance().signum() > 0) {
                withStock++;
            }
            if (f.openDemand().signum() > 0 && f.balance().compareTo(f.openDemand()) < 0) {
                short_++;
            }
        }
        return new FinishedGoods(units, withStock, short_);
    }

    // ----- Charts --------------------------------------------------------------

    /** Invoiced, credited and net sales per month across the trend window. Months with no sales are included as zero. */
    private List<MonthPoint> monthlySales(ReportFilter trend) {
        Map<String, BigDecimal[]> byMonth = months(trend);
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT DATE_FORMAT(invoice_date, '%Y-%m') AS m, SUM(grand_total) AS invoiced
                FROM invoices
                WHERE status <> 'CANCELLED' AND invoice_date BETWEEN ? AND ?
                GROUP BY m
                """, trend.start(), trend.end())) {
            byMonth.get(Db.text(row.get("m")))[0] = Db.money(row.get("invoiced"));
        }
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT DATE_FORMAT(credit_note_date, '%Y-%m') AS m, SUM(grand_total) AS credited
                FROM credit_notes
                WHERE credit_note_date BETWEEN ? AND ?
                GROUP BY m
                """, trend.start(), trend.end())) {
            byMonth.get(Db.text(row.get("m")))[1] = Db.money(row.get("credited"));
        }
        List<MonthPoint> points = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> entry : byMonth.entrySet()) {
            BigDecimal[] v = entry.getValue();
            points.add(new MonthPoint(entry.getKey(), v[0], v[1], v[0].subtract(v[1]), null, null));
        }
        return points;
    }

    /** Expected and good output per month, from completed runs. */
    private List<MonthPoint> productionByMonth(ReportFilter trend) {
        Map<String, BigDecimal[]> byMonth = months(trend);
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT DATE_FORMAT(run_date, '%Y-%m') AS m, SUM(expected_output) AS expected,
                       SUM(produced_quantity) AS good
                FROM production_runs
                WHERE status = 'COMPLETED' AND run_date BETWEEN ? AND ?
                GROUP BY m
                """, trend.start(), trend.end())) {
            BigDecimal[] v = byMonth.get(Db.text(row.get("m")));
            v[0] = Db.money(row.get("expected"));
            v[1] = Db.money(row.get("good"));
        }
        List<MonthPoint> points = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> entry : byMonth.entrySet()) {
            BigDecimal[] v = entry.getValue();
            points.add(new MonthPoint(entry.getKey(), null, null, null, v[0], v[1]));
        }
        return points;
    }

    /** Net sales against the total cost of completed runs, by month. */
    private List<RevenueCostPoint> revenueVsCost(ReportFilter trend, List<MonthPoint> monthly) {
        Map<String, BigDecimal> cost = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT DATE_FORMAT(run_date, '%Y-%m') AS m, SUM(total_run_cost) AS cost
                FROM production_runs
                WHERE status = 'COMPLETED' AND total_run_cost IS NOT NULL AND run_date BETWEEN ? AND ?
                GROUP BY m
                """, trend.start(), trend.end())) {
            cost.put(Db.text(row.get("m")), Db.money(row.get("cost")));
        }
        List<RevenueCostPoint> points = new ArrayList<>();
        for (MonthPoint m : monthly) {
            points.add(new RevenueCostPoint(m.month(), m.net(), cost.getOrDefault(m.month(), BigDecimal.ZERO)));
        }
        return points;
    }

    private List<ProductPoint> productSales(ReportFilter period) {
        List<ProductPoint> points = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.sku, p.name, SUM(ii.quantity) AS qty, SUM(ii.line_total) AS value
                FROM invoice_items ii
                JOIN invoices i ON i.id = ii.invoice_id
                JOIN products p ON p.id = ii.product_id
                WHERE i.status <> 'CANCELLED' AND i.invoice_date BETWEEN ? AND ?
                GROUP BY p.id, p.sku, p.name
                ORDER BY value DESC
                LIMIT %d
                """.formatted(TOP), period.start(), period.end())) {
            points.add(new ProductPoint(Db.text(row.get("sku")), Db.text(row.get("name")),
                    Db.money(row.get("qty")), Db.money(row.get("value"))));
        }
        return points;
    }

    /** Material cost of completed runs in the period, the largest first. Uncosted lines count as zero. */
    private List<MaterialPoint> materialConsumption(ReportFilter period) {
        List<MaterialPoint> points = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT COALESCE(rm.name, pm.name) AS name, u.code AS unit,
                       SUM(l.actual_issued_quantity) AS qty, SUM(COALESCE(l.material_cost, 0)) AS cost
                FROM production_run_lines l
                JOIN production_runs r ON r.id = l.production_run_id
                JOIN units_of_measure u ON u.id = l.unit_id
                LEFT JOIN raw_materials rm ON rm.id = l.raw_material_id
                LEFT JOIN packaging_materials pm ON pm.id = l.packaging_material_id
                WHERE r.status = 'COMPLETED' AND r.run_date BETWEEN ? AND ?
                GROUP BY COALESCE(rm.name, pm.name), u.code
                ORDER BY cost DESC
                LIMIT %d
                """.formatted(TOP), period.start(), period.end())) {
            points.add(new MaterialPoint(Db.text(row.get("name")), Db.text(row.get("unit")),
                    Db.money(row.get("qty")), Db.money(row.get("cost"))));
        }
        return points;
    }

    /** Outstanding balance by days past due. The buckets are the same as the ageing report. */
    private static List<AgeingPoint> ageing(List<SalesReports.OpenInvoice> open) {
        String[] names = {"Not due", "1–30 days", "31–60 days", "61–90 days", "Over 90 days"};
        BigDecimal[] amounts = new BigDecimal[names.length];
        long[] counts = new long[names.length];
        for (int i = 0; i < names.length; i++) {
            amounts[i] = BigDecimal.ZERO;
        }
        for (SalesReports.OpenInvoice invoice : open) {
            long days = invoice.daysPastDue();
            int bucket = days <= 0 ? 0 : days <= 30 ? 1 : days <= 60 ? 2 : days <= 90 ? 3 : 4;
            amounts[bucket] = amounts[bucket].add(invoice.outstanding());
            counts[bucket]++;
        }
        List<AgeingPoint> points = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            points.add(new AgeingPoint(names[i], amounts[i], counts[i]));
        }
        return points;
    }

    // ----- Alerts --------------------------------------------------------------

    /** Raw and packaging items at or below their reorder level. Items with no reorder level are not alerted. */
    private List<StockAlert> lowStockRows() {
        List<StockAlert> alerts = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT 'Raw material' AS kind, rm.code, rm.name, u.code AS unit, rm.reorder_level, COALESCE(b.bal, 0) AS balance
                FROM raw_materials rm
                JOIN units_of_measure u ON u.id = rm.unit_id
                LEFT JOIN (SELECT raw_material_id, SUM(quantity) AS bal FROM stock_movements
                           WHERE raw_material_id IS NOT NULL GROUP BY raw_material_id) b ON b.raw_material_id = rm.id
                WHERE rm.active = 1 AND rm.reorder_level > 0 AND COALESCE(b.bal, 0) <= rm.reorder_level
                UNION ALL
                SELECT 'Packaging', pm.code, pm.name, u.code, pm.reorder_level, COALESCE(b.bal, 0)
                FROM packaging_materials pm
                JOIN units_of_measure u ON u.id = pm.unit_id
                LEFT JOIN (SELECT packaging_material_id, SUM(quantity) AS bal FROM stock_movements
                           WHERE packaging_material_id IS NOT NULL GROUP BY packaging_material_id) b
                       ON b.packaging_material_id = pm.id
                WHERE pm.active = 1 AND pm.reorder_level > 0 AND COALESCE(b.bal, 0) <= pm.reorder_level
                ORDER BY 2
                """)) {
            alerts.add(new StockAlert(Db.text(row.get("kind")), Db.text(row.get("code")), Db.text(row.get("name")),
                    Db.text(row.get("unit")), Db.money(row.get("balance")), Db.money(row.get("reorder_level"))));
        }
        return alerts;
    }

    /**
     * Current stock and open demand of each product. Open demand is approved, invoiced or partly dispatched order
     * quantity that has not been dispatched yet.
     */
    private List<FinishedAlert> finishedGoodsRows() {
        List<FinishedAlert> rows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.sku, p.name, u.code AS unit, COALESCE(b.bal, 0) AS balance,
                       COALESCE(d.demand, 0) - COALESCE(x.dispatched, 0) AS open_demand
                FROM products p
                JOIN units_of_measure u ON u.id = p.unit_id
                LEFT JOIN (SELECT product_id, SUM(quantity) AS bal FROM stock_movements
                           WHERE product_id IS NOT NULL GROUP BY product_id) b ON b.product_id = p.id
                LEFT JOIN (SELECT soi.product_id, SUM(soi.quantity) AS demand
                           FROM sales_order_items soi
                           JOIN sales_orders so ON so.id = soi.sales_order_id
                           WHERE so.status IN ('APPROVED', 'INVOICED', 'PARTIALLY_DISPATCHED')
                           GROUP BY soi.product_id) d ON d.product_id = p.id
                LEFT JOIN (SELECT soi.product_id, SUM(di.quantity) AS dispatched
                           FROM dispatch_items di
                           JOIN dispatches dp ON dp.id = di.dispatch_id AND dp.status <> 'CANCELLED'
                           JOIN sales_order_items soi ON soi.id = di.sales_order_item_id
                           JOIN sales_orders so ON so.id = soi.sales_order_id
                           WHERE so.status IN ('APPROVED', 'INVOICED', 'PARTIALLY_DISPATCHED')
                           GROUP BY soi.product_id) x ON x.product_id = p.id
                WHERE p.active = 1 OR b.bal IS NOT NULL OR d.demand IS NOT NULL
                ORDER BY p.sku
                """)) {
            rows.add(new FinishedAlert(Db.text(row.get("sku")), Db.text(row.get("name")), Db.text(row.get("unit")),
                    Db.money(row.get("balance")), Db.money(row.get("open_demand"))));
        }
        return rows;
    }

    private static AlertGroup<FinishedAlert> insufficientFinished(List<FinishedAlert> finished) {
        List<FinishedAlert> short_ = new ArrayList<>();
        for (FinishedAlert f : finished) {
            if (f.openDemand().signum() > 0 && f.balance().compareTo(f.openDemand()) < 0) {
                short_.add(f);
            }
        }
        return new AlertGroup<>(short_.size(), short_.stream().limit(TOP).toList());
    }

    private AlertGroup<RunAlert> yieldAlerts(ReportFilter period) {
        long count = varianceCount(period);
        List<RunAlert> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT r.run_no, r.run_date, p.sku, r.expected_output, r.produced_quantity, r.yield_variance_pct
                FROM production_runs r
                JOIN boms b ON b.id = r.bom_id
                JOIN products p ON p.id = b.product_id
                WHERE r.status = 'COMPLETED' AND r.flagged = 1 AND r.run_date BETWEEN ? AND ?
                ORDER BY r.run_date DESC, r.id DESC
                LIMIT %d
                """.formatted(TOP), period.start(), period.end())) {
            items.add(new RunAlert(Db.text(row.get("run_no")), Db.date(row.get("run_date")), Db.text(row.get("sku")),
                    Db.money(row.get("expected_output")), Db.money(row.get("produced_quantity")),
                    Db.decimalOrNull(row.get("yield_variance_pct"))));
        }
        return new AlertGroup<>(count, items);
    }

    /** Material issued above plan, in runs flagged for consumption. */
    private AlertGroup<ConsumptionAlert> consumptionAlerts(ReportFilter period) {
        long count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM production_run_lines l
                JOIN production_runs r ON r.id = l.production_run_id
                WHERE r.status = 'COMPLETED' AND l.consumption_alert = 1
                  AND l.actual_issued_quantity > l.planned_quantity AND r.run_date BETWEEN ? AND ?
                """, Long.class, period.start(), period.end());
        List<ConsumptionAlert> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT r.run_no, r.run_date, p.sku, COALESCE(rm.name, pm.name) AS material, u.code AS unit,
                       l.planned_quantity, l.actual_issued_quantity, l.consumption_variance_pct
                FROM production_run_lines l
                JOIN production_runs r ON r.id = l.production_run_id
                JOIN boms b ON b.id = r.bom_id
                JOIN products p ON p.id = b.product_id
                JOIN units_of_measure u ON u.id = l.unit_id
                LEFT JOIN raw_materials rm ON rm.id = l.raw_material_id
                LEFT JOIN packaging_materials pm ON pm.id = l.packaging_material_id
                WHERE r.status = 'COMPLETED' AND l.consumption_alert = 1
                  AND l.actual_issued_quantity > l.planned_quantity AND r.run_date BETWEEN ? AND ?
                ORDER BY r.run_date DESC, l.id DESC
                LIMIT %d
                """.formatted(TOP), period.start(), period.end())) {
            items.add(new ConsumptionAlert(Db.text(row.get("run_no")), Db.date(row.get("run_date")),
                    Db.text(row.get("sku")), Db.text(row.get("material")), Db.text(row.get("unit")),
                    Db.money(row.get("planned_quantity")), Db.money(row.get("actual_issued_quantity")),
                    Db.decimalOrNull(row.get("consumption_variance_pct"))));
        }
        return new AlertGroup<>(count, items);
    }

    /** Orders waiting for approval, oldest first. */
    private AlertGroup<PendingOrder> pendingOrders() {
        long count = jdbc.queryForObject("SELECT COUNT(*) FROM sales_orders WHERE status = 'SUBMITTED'", Long.class);
        List<PendingOrder> items = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT so.order_no, c.name AS customer, so.order_date, so.grand_total
                FROM sales_orders so
                JOIN customers c ON c.id = so.customer_id
                WHERE so.status = 'SUBMITTED'
                ORDER BY so.submitted_at, so.id
                LIMIT %d
                """.formatted(TOP))) {
            items.add(new PendingOrder(Db.text(row.get("order_no")), Db.text(row.get("customer")),
                    Db.date(row.get("order_date")), Db.money(row.get("grand_total"))));
        }
        return new AlertGroup<>(count, items);
    }

    /** Customers with invoices past their due date, largest overdue amount first. */
    private static AlertGroup<OverdueCustomer> overdueCustomers(List<SalesReports.OpenInvoice> open) {
        Map<String, OverdueCustomer> byCustomer = new LinkedHashMap<>();
        Map<String, BigDecimal[]> sums = new HashMap<>();
        Map<String, Long> maxDays = new HashMap<>();
        for (SalesReports.OpenInvoice invoice : open) {
            BigDecimal[] s = sums.computeIfAbsent(invoice.customerName(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            s[1] = s[1].add(invoice.outstanding());
            if (invoice.daysPastDue() > 0) {
                s[0] = s[0].add(invoice.outstanding());
                maxDays.merge(invoice.customerName(), invoice.daysPastDue(), Math::max);
            }
        }
        for (Map.Entry<String, BigDecimal[]> entry : sums.entrySet()) {
            if (entry.getValue()[0].signum() > 0) {
                byCustomer.put(entry.getKey(), new OverdueCustomer(entry.getKey(), entry.getValue()[0],
                        entry.getValue()[1], maxDays.getOrDefault(entry.getKey(), 0L)));
            }
        }
        List<OverdueCustomer> items = byCustomer.values().stream()
                .sorted((a, b) -> b.overdue().compareTo(a.overdue()))
                .toList();
        return new AlertGroup<>(items.size(), items.stream().limit(TOP).toList());
    }

    // ----- Helpers -------------------------------------------------------------

    /** One entry per month in the window, in order. Each entry holds [invoiced, credited] or [expected, good]. */
    private static Map<String, BigDecimal[]> months(ReportFilter window) {
        Map<String, BigDecimal[]> months = new LinkedHashMap<>();
        YearMonth first = YearMonth.from(window.start());
        YearMonth last = YearMonth.from(window.end());
        for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
            months.put(m.toString(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        return months;
    }
}
