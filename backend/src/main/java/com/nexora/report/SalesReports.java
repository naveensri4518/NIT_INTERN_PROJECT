package com.nexora.report;

import static com.nexora.report.Report.Kind.DATE;
import static com.nexora.report.Report.Kind.INTEGER;
import static com.nexora.report.Report.Kind.MONEY;
import static com.nexora.report.Report.Kind.QUANTITY;
import static com.nexora.report.Report.Kind.TEXT;

import com.nexora.report.Report.Built;
import com.nexora.report.Report.Section;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Sales and receivables reports. Every number comes from the invoice, credit note and payment tables. Cancelled
 * invoices are left out. A credit note counts in the month or period in which it is dated.
 */
@Component
public class SalesReports {

    private final JdbcTemplate jdbc;

    public SalesReports(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ----- Monthly sales register ----------------------------------------------

    Built monthlySalesRegister(ReportFilter f) {
        boolean invoices = f.transactionType() == null || f.transactionType().equals("INVOICE");
        boolean credits = f.transactionType() == null || f.transactionType().equals("CREDIT_NOTE");
        Map<String, Month> months = new TreeMap<>();

        if (invoices) {
            for (Map<String, Object> row : jdbc.queryForList("""
                    SELECT DATE_FORMAT(i.invoice_date, '%Y-%m') AS month_key, COUNT(*) AS cnt,
                           SUM(i.taxable_total) AS taxable, SUM(i.cgst_total) AS cgst,
                           SUM(i.sgst_total) AS sgst, SUM(i.igst_total) AS igst, SUM(i.grand_total) AS total
                    FROM invoices i
                    WHERE i.status <> 'CANCELLED' AND i.invoice_date BETWEEN ? AND ?
                      AND (? IS NULL OR i.customer_id = ?)
                    GROUP BY month_key
                    """, f.start(), f.end(), f.customerId(), f.customerId())) {
                Month month = months.computeIfAbsent(Db.text(row.get("month_key")), k -> new Month());
                month.invoices = Db.count(row.get("cnt"));
                month.taxable = Db.money(row.get("taxable"));
                month.cgst = Db.money(row.get("cgst"));
                month.sgst = Db.money(row.get("sgst"));
                month.igst = Db.money(row.get("igst"));
                month.total = Db.money(row.get("total"));
            }
        }
        if (credits) {
            for (Map<String, Object> row : jdbc.queryForList("""
                    SELECT DATE_FORMAT(c.credit_note_date, '%Y-%m') AS month_key, COUNT(*) AS cnt,
                           SUM(c.grand_total) AS total
                    FROM credit_notes c
                    WHERE c.credit_note_date BETWEEN ? AND ? AND (? IS NULL OR c.customer_id = ?)
                    GROUP BY month_key
                    """, f.start(), f.end(), f.customerId(), f.customerId())) {
                Month month = months.computeIfAbsent(Db.text(row.get("month_key")), k -> new Month());
                month.credits = Db.count(row.get("cnt"));
                month.creditTotal = Db.money(row.get("total"));
            }
        }

        List<List<Object>> rows = new ArrayList<>();
        for (Map.Entry<String, Month> entry : months.entrySet()) {
            Month m = entry.getValue();
            rows.add(Arrays.asList(entry.getKey(), m.invoices, m.taxable, m.cgst, m.sgst, m.igst, m.total,
                    m.credits, m.creditTotal, m.total.subtract(m.creditTotal)));
        }
        var columns = Report.columns("Month", TEXT, "Invoices", INTEGER, "Taxable value", MONEY, "CGST", MONEY,
                "SGST", MONEY, "IGST", MONEY, "Invoice total", MONEY, "Credit notes", INTEGER,
                "Credit note total", MONEY, "Net invoiced", MONEY);
        Section section = new Section("Monthly sales register",
                "Invoice totals exclude cancelled invoices. Net invoiced is the invoice total less the credit note total.",
                columns, rows, Report.totals(columns, rows, 1, 2, 3, 4, 5, 6, 7, 8, 9));
        return new Built(List.of(section), List.of());
    }

    private static final class Month {
        long invoices;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        long credits;
        BigDecimal creditTotal = BigDecimal.ZERO;
    }

    // ----- Customer-wise sales -------------------------------------------------

    Built customerSales(ReportFilter f) {
        Map<Long, Map<String, Object>> customers = customerLookup();
        Map<Long, Totals> byCustomer = new LinkedHashMap<>();

        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT i.customer_id, COUNT(*) AS cnt, SUM(i.taxable_total) AS taxable,
                       SUM(i.cgst_total + i.sgst_total + i.igst_total) AS tax, SUM(i.grand_total) AS total,
                       MAX(i.invoice_date) AS last_invoice
                FROM invoices i
                WHERE i.status <> 'CANCELLED' AND i.invoice_date BETWEEN ? AND ?
                  AND (? IS NULL OR i.customer_id = ?)
                GROUP BY i.customer_id
                """, f.start(), f.end(), f.customerId(), f.customerId())) {
            Totals t = byCustomer.computeIfAbsent(((Number) row.get("customer_id")).longValue(), k -> new Totals());
            t.invoices = Db.count(row.get("cnt"));
            t.taxable = Db.money(row.get("taxable"));
            t.tax = Db.money(row.get("tax"));
            t.total = Db.money(row.get("total"));
            t.lastInvoice = Db.date(row.get("last_invoice"));
        }
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT c.customer_id, SUM(c.grand_total) AS total
                FROM credit_notes c
                WHERE c.credit_note_date BETWEEN ? AND ? AND (? IS NULL OR c.customer_id = ?)
                GROUP BY c.customer_id
                """, f.start(), f.end(), f.customerId(), f.customerId())) {
            Totals t = byCustomer.computeIfAbsent(((Number) row.get("customer_id")).longValue(), k -> new Totals());
            t.creditTotal = Db.money(row.get("total"));
        }

        List<List<Object>> rows = new ArrayList<>();
        for (Map.Entry<Long, Totals> entry : byCustomer.entrySet()) {
            Map<String, Object> customer = customers.getOrDefault(entry.getKey(), Map.of());
            Totals t = entry.getValue();
            rows.add(Arrays.asList(Db.text(customer.get("code")), Db.text(customer.get("name")),
                    Db.text(customer.get("gstin")), Db.text(customer.get("state_name")),
                    t.invoices, t.taxable, t.tax, t.total, t.creditTotal, t.total.subtract(t.creditTotal),
                    t.lastInvoice == null ? "" : t.lastInvoice.toString()));
        }
        var columns = Report.columns("Code", TEXT, "Customer", TEXT, "GSTIN", TEXT, "State", TEXT,
                "Invoices", INTEGER, "Taxable value", MONEY, "GST", MONEY, "Invoice total", MONEY,
                "Credit note total", MONEY, "Net sales", MONEY, "Last invoice", DATE);
        Section section = new Section("Customer-wise sales",
                "Customers with no invoice or credit note in the period are not listed.",
                columns, rows, Report.totals(columns, rows, 4, 5, 6, 7, 8, 9));
        return new Built(List.of(section), List.of());
    }

    private static final class Totals {
        long invoices;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal creditTotal = BigDecimal.ZERO;
        LocalDate lastInvoice;
    }

    private Map<Long, Map<String, Object>> customerLookup() {
        Map<Long, Map<String, Object>> customers = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT id, code, name, gstin, state_name FROM customers")) {
            customers.put(((Number) row.get("id")).longValue(), row);
        }
        return customers;
    }

    // ----- Product-wise sales --------------------------------------------------

    Built productSales(ReportFilter f) {
        Map<Long, Map<String, Object>> products = productLookup();
        Map<Long, LineTotals> byProduct = new LinkedHashMap<>();

        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT ii.product_id, MAX(ii.hsn_code) AS hsn, COUNT(DISTINCT ii.invoice_id) AS invoices,
                       SUM(ii.quantity) AS qty, SUM(ii.taxable_amount) AS taxable,
                       SUM(ii.cgst_amount + ii.sgst_amount + ii.igst_amount) AS tax, SUM(ii.line_total) AS total
                FROM invoice_items ii
                JOIN invoices i ON i.id = ii.invoice_id
                WHERE i.status <> 'CANCELLED' AND i.invoice_date BETWEEN ? AND ?
                  AND (? IS NULL OR i.customer_id = ?) AND (? IS NULL OR ii.product_id = ?)
                GROUP BY ii.product_id
                """, f.start(), f.end(), f.customerId(), f.customerId(), f.productId(), f.productId())) {
            LineTotals t = byProduct.computeIfAbsent(((Number) row.get("product_id")).longValue(), k -> new LineTotals());
            t.hsn = Db.text(row.get("hsn"));
            t.invoices = Db.count(row.get("invoices"));
            t.quantity = Db.money(row.get("qty"));
            t.taxable = Db.money(row.get("taxable"));
            t.tax = Db.money(row.get("tax"));
            t.total = Db.money(row.get("total"));
        }
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT cni.product_id, SUM(cni.quantity) AS qty, SUM(cni.line_total) AS total
                FROM credit_note_items cni
                JOIN credit_notes c ON c.id = cni.credit_note_id
                WHERE c.credit_note_date BETWEEN ? AND ?
                  AND (? IS NULL OR c.customer_id = ?) AND (? IS NULL OR cni.product_id = ?)
                GROUP BY cni.product_id
                """, f.start(), f.end(), f.customerId(), f.customerId(), f.productId(), f.productId())) {
            LineTotals t = byProduct.computeIfAbsent(((Number) row.get("product_id")).longValue(), k -> new LineTotals());
            t.creditedQuantity = Db.money(row.get("qty"));
            t.creditTotal = Db.money(row.get("total"));
        }

        List<List<Object>> rows = new ArrayList<>();
        for (Map.Entry<Long, LineTotals> entry : byProduct.entrySet()) {
            Map<String, Object> product = products.getOrDefault(entry.getKey(), Map.of());
            LineTotals t = entry.getValue();
            rows.add(Arrays.asList(Db.text(product.get("sku")), Db.text(product.get("name")), t.hsn == null ? "" : t.hsn,
                    t.invoices, t.quantity, t.taxable, t.tax, t.total, t.creditedQuantity, t.creditTotal,
                    t.quantity.subtract(t.creditedQuantity), t.total.subtract(t.creditTotal)));
        }
        var columns = Report.columns("SKU", TEXT, "Product", TEXT, "HSN", TEXT, "Invoices", INTEGER,
                "Quantity invoiced", QUANTITY, "Taxable value", MONEY, "GST", MONEY, "Invoice total", MONEY,
                "Quantity credited", QUANTITY, "Credit note total", MONEY, "Net quantity", QUANTITY,
                "Net sales", MONEY);
        Section section = new Section("Product-wise sales",
                "Quantities are in each product's unit. Credit notes reduce the quantity and value of the product they credit.",
                columns, rows, Report.totals(columns, rows, 3, 5, 6, 7, 8, 9, 10, 11));
        return new Built(List.of(section), List.of());
    }

    private static final class LineTotals {
        String hsn;
        long invoices;
        BigDecimal quantity = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal creditedQuantity = BigDecimal.ZERO;
        BigDecimal creditTotal = BigDecimal.ZERO;
    }

    private Map<Long, Map<String, Object>> productLookup() {
        Map<Long, Map<String, Object>> products = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT id, sku, name FROM products")) {
            products.put(((Number) row.get("id")).longValue(), row);
        }
        return products;
    }

    // ----- Customer collections ------------------------------------------------

    Built collections(ReportFilter f) {
        String mode = f.transactionType();
        Map<Long, BigDecimal> applied = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT pa.payment_id, SUM(pa.amount) AS applied
                FROM payment_allocations pa
                JOIN payments p ON p.id = pa.payment_id
                WHERE p.status = 'ACTIVE' AND p.payment_date BETWEEN ? AND ?
                  AND (? IS NULL OR p.customer_id = ?) AND (? IS NULL OR p.mode = ?)
                GROUP BY pa.payment_id
                """, f.start(), f.end(), f.customerId(), f.customerId(), mode, mode)) {
            applied.put(((Number) row.get("payment_id")).longValue(), Db.money(row.get("applied")));
        }

        List<Map<String, Object>> payments = jdbc.queryForList("""
                SELECT p.id, p.payment_no, p.payment_date, p.mode, p.reference_no, p.amount,
                       c.code AS customer_code, c.name AS customer_name, p.customer_id
                FROM payments p
                JOIN customers c ON c.id = p.customer_id
                WHERE p.status = 'ACTIVE' AND p.payment_date BETWEEN ? AND ?
                  AND (? IS NULL OR p.customer_id = ?) AND (? IS NULL OR p.mode = ?)
                ORDER BY p.payment_date, p.id
                """, f.start(), f.end(), f.customerId(), f.customerId(), mode, mode);

        Map<Long, Collected> byCustomer = new LinkedHashMap<>();
        Map<String, Collected> byMode = new TreeMap<>();
        List<List<Object>> detail = new ArrayList<>();
        for (Map<String, Object> row : payments) {
            long paymentId = ((Number) row.get("id")).longValue();
            BigDecimal amount = Db.money(row.get("amount"));
            BigDecimal paid = applied.getOrDefault(paymentId, BigDecimal.ZERO);
            BigDecimal advance = amount.subtract(paid);
            byCustomer.computeIfAbsent(((Number) row.get("customer_id")).longValue(),
                    k -> new Collected(Db.text(row.get("customer_code")), Db.text(row.get("customer_name")))).add(amount, paid);
            byMode.computeIfAbsent(Db.text(row.get("mode")), k -> new Collected(null, null)).add(amount, paid);
            detail.add(Arrays.asList(Db.text(row.get("payment_no")), Db.date(row.get("payment_date")),
                    Db.text(row.get("customer_name")), Db.text(row.get("mode")),
                    Db.text(row.get("reference_no")) == null ? "" : Db.text(row.get("reference_no")),
                    amount, paid, advance));
        }

        List<List<Object>> customerRows = new ArrayList<>();
        for (Collected c : byCustomer.values()) {
            customerRows.add(Arrays.asList(c.code, c.name, c.count, c.received, c.applied, c.received.subtract(c.applied)));
        }
        List<List<Object>> modeRows = new ArrayList<>();
        for (Map.Entry<String, Collected> entry : byMode.entrySet()) {
            Collected c = entry.getValue();
            modeRows.add(Arrays.asList(entry.getKey(), c.count, c.received, c.applied, c.received.subtract(c.applied)));
        }

        var customerColumns = Report.columns("Code", TEXT, "Customer", TEXT, "Payments", INTEGER,
                "Received", MONEY, "Applied to invoices", MONEY, "Advance held", MONEY);
        var modeColumns = Report.columns("Mode", TEXT, "Payments", INTEGER, "Received", MONEY,
                "Applied to invoices", MONEY, "Advance held", MONEY);
        var detailColumns = Report.columns("Payment", TEXT, "Date", DATE, "Customer", TEXT, "Mode", TEXT,
                "Reference", TEXT, "Amount", MONEY, "Applied", MONEY, "Advance", MONEY);
        return new Built(List.of(
                new Section("By customer", "Advance held is the amount not yet applied to any invoice.",
                        customerColumns, customerRows, Report.totals(customerColumns, customerRows, 2, 3, 4, 5)),
                new Section("By mode", null, modeColumns, modeRows, Report.totals(modeColumns, modeRows, 1, 2, 3, 4)),
                new Section("Payments", "Voided payments are not counted.", detailColumns, detail,
                        Report.totals(detailColumns, detail, 5, 6, 7))),
                List.of("Applied is the amount of each payment allocated to invoices, including advance applied later."));
    }

    private static final class Collected {
        final String code;
        final String name;
        long count;
        BigDecimal received = BigDecimal.ZERO;
        BigDecimal applied = BigDecimal.ZERO;

        Collected(String code, String name) {
            this.code = code;
            this.name = name;
        }

        void add(BigDecimal amount, BigDecimal paid) {
            count++;
            received = received.add(amount);
            applied = applied.add(paid);
        }
    }

    // ----- Outstanding receivables and ageing ----------------------------------

    /** Invoices with a balance as of the as-of date. Balance = invoice total − credit notes − active payments. */
    List<OpenInvoice> openInvoices(ReportFilter f) {
        String asOfEnd = ReportFilter.utcStart(f.end().plusDays(1));
        List<OpenInvoice> open = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT i.invoice_no, i.invoice_date, i.due_date, i.customer_id, c.name AS customer_name, i.grand_total,
                       (SELECT COALESCE(SUM(cn.grand_total), 0) FROM credit_notes cn
                         WHERE cn.invoice_id = i.id AND cn.credit_note_date <= ?) AS credited,
                       (SELECT COALESCE(SUM(pa.amount), 0) FROM payment_allocations pa
                         JOIN payments p ON p.id = pa.payment_id
                         WHERE pa.invoice_id = i.id AND pa.allocated_at < ?
                           AND (p.status = 'ACTIVE' OR p.voided_at >= ?)) AS paid
                FROM invoices i
                JOIN customers c ON c.id = i.customer_id
                WHERE i.status <> 'CANCELLED' AND i.invoice_date <= ? AND (? IS NULL OR i.customer_id = ?)
                ORDER BY c.name, i.invoice_date, i.id
                """, f.end(), asOfEnd, asOfEnd, f.end(), f.customerId(), f.customerId())) {
            BigDecimal grand = Db.money(row.get("grand_total"));
            BigDecimal credited = Db.money(row.get("credited"));
            BigDecimal paid = Db.money(row.get("paid"));
            BigDecimal outstanding = grand.subtract(credited).subtract(paid);
            if (outstanding.signum() <= 0) {
                continue;
            }
            LocalDate invoiceDate = Db.date(row.get("invoice_date"));
            LocalDate due = Db.date(row.get("due_date")) == null ? invoiceDate : Db.date(row.get("due_date"));
            long overdue = Math.max(0, ChronoUnit.DAYS.between(due, f.end()));
            open.add(new OpenInvoice(((Number) row.get("customer_id")).longValue(), Db.text(row.get("customer_name")),
                    Db.text(row.get("invoice_no")), invoiceDate, due, grand, credited, paid, outstanding, overdue));
        }
        return open;
    }

    Built outstandingReceivables(ReportFilter f) {
        List<List<Object>> rows = new ArrayList<>();
        for (OpenInvoice o : openInvoices(f)) {
            rows.add(Arrays.asList(o.customerName(), o.invoiceNo(), o.invoiceDate(), o.dueDate(), o.grandTotal(),
                    o.credited(), o.paid(), o.outstanding(), o.daysPastDue()));
        }
        var columns = Report.columns("Customer", TEXT, "Invoice", TEXT, "Invoice date", DATE, "Due date", DATE,
                "Invoice total", MONEY, "Credited", MONEY, "Paid", MONEY, "Outstanding", MONEY,
                "Days past due", INTEGER);
        Section section = new Section("Outstanding receivables",
                "Invoice total less credit notes and active payments dated on or before the as-of date.",
                columns, rows, Report.totals(columns, rows, 4, 5, 6, 7));
        return new Built(List.of(section), List.of());
    }

    /** Outstanding balance by customer, in days-past-due buckets. Its total equals the outstanding report's total. */
    Built receivablesAgeing(ReportFilter f) {
        Map<Long, Ageing> byCustomer = new LinkedHashMap<>();
        for (OpenInvoice o : openInvoices(f)) {
            byCustomer.computeIfAbsent(o.customerId(), k -> new Ageing(o.customerName())).add(o);
        }
        List<List<Object>> rows = new ArrayList<>();
        for (Ageing a : byCustomer.values()) {
            rows.add(Arrays.asList(a.name, a.buckets[0], a.buckets[1], a.buckets[2], a.buckets[3], a.buckets[4], a.total));
        }
        var columns = Report.columns("Customer", TEXT, "Not due", MONEY, "1–30 days", MONEY, "31–60 days", MONEY,
                "61–90 days", MONEY, "Over 90 days", MONEY, "Total outstanding", MONEY);
        Section section = new Section("Receivables ageing",
                "Days past due are counted from the due date (or the invoice date when no due date is set), as of the as-of date.",
                columns, rows, Report.totals(columns, rows, 1, 2, 3, 4, 5, 6));
        return new Built(List.of(section), List.of());
    }

    private static final class Ageing {
        final String name;
        final BigDecimal[] buckets = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO};
        BigDecimal total = BigDecimal.ZERO;

        Ageing(String name) {
            this.name = name;
        }

        void add(OpenInvoice o) {
            long days = o.daysPastDue();
            int bucket = days <= 0 ? 0 : days <= 30 ? 1 : days <= 60 ? 2 : days <= 90 ? 3 : 4;
            buckets[bucket] = buckets[bucket].add(o.outstanding());
            total = total.add(o.outstanding());
        }
    }

    /** One open invoice with its balance. Shared by the outstanding report and the ageing report. */
    record OpenInvoice(long customerId, String customerName, String invoiceNo, LocalDate invoiceDate,
                       LocalDate dueDate, BigDecimal grandTotal, BigDecimal credited, BigDecimal paid,
                       BigDecimal outstanding, long daysPastDue) {
    }
}
