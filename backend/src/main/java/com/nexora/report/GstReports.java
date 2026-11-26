package com.nexora.report;

import static com.nexora.report.Report.Kind.INTEGER;
import static com.nexora.report.Report.Kind.MONEY;
import static com.nexora.report.Report.Kind.PERCENT;
import static com.nexora.report.Report.Kind.QUANTITY;
import static com.nexora.report.Report.Kind.TEXT;

import com.nexora.report.Report.Built;
import com.nexora.report.Report.Section;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * GST outward supply summary. The sections are laid out to match the GSTR-1 and GSTR-3B forms, so the figures can be
 * copied into the return. This report does not file anything, and it does not decide the place of supply or the
 * tax treatment: those come from the stored invoice.
 */
@Component
public class GstReports {

    /** Invoices above this value to an unregistered buyer, inter-state, are B2C large (GSTR-1 table 5). */
    static final BigDecimal B2CL_THRESHOLD = new BigDecimal("250000");

    /**
     * Category of a document, from the snapshot on the invoice. A buyer with a GSTIN is B2B. Otherwise an inter-state
     * invoice above the threshold is B2CL, and anything else is B2CS.
     */
    private static final String CATEGORY_SQL = """
            CASE
              WHEN i.customer_gstin IS NOT NULL AND i.customer_gstin <> '' THEN 'B2B'
              WHEN i.supply_type = 'INTER_STATE' AND i.grand_total > 250000 THEN 'B2CL'
              ELSE 'B2CS'
            END
            """;

    private final JdbcTemplate jdbc;

    public GstReports(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Built gstOutwardSummary(ReportFilter f) {
        Map<String, Rate> invoicedByRate = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT %s AS category, ii.gst_rate, COUNT(DISTINCT i.id) AS documents,
                       SUM(ii.taxable_amount) AS taxable, SUM(ii.cgst_amount) AS cgst,
                       SUM(ii.sgst_amount) AS sgst, SUM(ii.igst_amount) AS igst
                FROM invoice_items ii
                JOIN invoices i ON i.id = ii.invoice_id
                WHERE i.status <> 'CANCELLED' AND i.invoice_date BETWEEN ? AND ?
                  AND (? IS NULL OR i.customer_id = ?)
                GROUP BY category, ii.gst_rate
                ORDER BY category, ii.gst_rate
                """.formatted(CATEGORY_SQL), f.start(), f.end(), f.customerId(), f.customerId())) {
            invoicedByRate.put(key(row), Rate.of(row));
        }

        Map<String, Rate> creditedByRate = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT %s AS category, cni.gst_rate, COUNT(DISTINCT c.id) AS documents,
                       SUM(cni.taxable_amount) AS taxable, SUM(cni.cgst_amount) AS cgst,
                       SUM(cni.sgst_amount) AS sgst, SUM(cni.igst_amount) AS igst
                FROM credit_note_items cni
                JOIN credit_notes c ON c.id = cni.credit_note_id
                JOIN invoices i ON i.id = c.invoice_id
                WHERE c.credit_note_date BETWEEN ? AND ? AND (? IS NULL OR c.customer_id = ?)
                GROUP BY category, cni.gst_rate
                ORDER BY category, cni.gst_rate
                """.formatted(CATEGORY_SQL), f.start(), f.end(), f.customerId(), f.customerId())) {
            creditedByRate.put(key(row), Rate.of(row));
        }

        // Section 1: outward supplies by GSTR-1 table, category and rate. Credit notes follow the category of their invoice.
        List<List<Object>> tableRows = new ArrayList<>();
        for (Rate r : invoicedByRate.values()) {
            tableRows.add(Arrays.asList(tableFor(r.category, false), label(r.category), r.rate, r.documents,
                    r.taxable, r.cgst, r.sgst, r.igst, r.tax()));
        }
        for (Rate r : creditedByRate.values()) {
            tableRows.add(Arrays.asList(tableFor(r.category, true), label(r.category) + " – credit notes", r.rate,
                    r.documents, r.taxable, r.cgst, r.sgst, r.igst, r.tax()));
        }
        var tableColumns = Report.columns("GSTR-1 table", TEXT, "Category", TEXT, "GST rate", PERCENT,
                "Documents", INTEGER, "Taxable value", MONEY, "CGST", MONEY, "SGST", MONEY, "IGST", MONEY,
                "Total tax", MONEY);
        Section tables = new Section("Outward supplies by GSTR-1 table",
                "Invoices and credit notes shown separately. Credit notes are not netted here; see the GSTR-3B section.",
                tableColumns, tableRows, Report.totals(tableColumns, tableRows, 3, 4, 5, 6, 7, 8));

        // Section 2: GSTR-3B table 3.1(a), net of credit notes.
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        for (Rate r : invoicedByRate.values()) {
            taxable = taxable.add(r.taxable);
            cgst = cgst.add(r.cgst);
            sgst = sgst.add(r.sgst);
            igst = igst.add(r.igst);
        }
        for (Rate r : creditedByRate.values()) {
            taxable = taxable.subtract(r.taxable);
            cgst = cgst.subtract(r.cgst);
            sgst = sgst.subtract(r.sgst);
            igst = igst.subtract(r.igst);
        }
        var threeBColumns = Report.columns("GSTR-3B row", TEXT, "Taxable value", MONEY, "IGST", MONEY, "CGST", MONEY,
                "SGST", MONEY, "Total tax", MONEY);
        List<List<Object>> threeBRows = List.of(Arrays.asList(
                "3.1(a) Outward taxable supplies (other than zero rated, nil rated and exempted)",
                taxable, igst, cgst, sgst, cgst.add(sgst).add(igst)));
        Section threeB = new Section("GSTR-3B table 3.1(a), net of credit notes",
                "Invoices less credit notes dated in the period. Zero-rated, nil-rated and exempt supplies are not "
                        + "separated by this system, so rows 3.1(b) to 3.1(e) are not produced.",
                threeBColumns, threeBRows, null);

        // Section 3: HSN summary, GSTR-1 table 12. Invoices only.
        List<List<Object>> hsnRows = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT ii.hsn_code, MAX(ii.product_name) AS description, MAX(ii.unit_code) AS unit,
                       ii.gst_rate, SUM(ii.quantity) AS qty, SUM(ii.taxable_amount) AS taxable,
                       SUM(ii.cgst_amount + ii.sgst_amount + ii.igst_amount) AS tax
                FROM invoice_items ii
                JOIN invoices i ON i.id = ii.invoice_id
                WHERE i.status <> 'CANCELLED' AND i.invoice_date BETWEEN ? AND ?
                  AND (? IS NULL OR i.customer_id = ?)
                GROUP BY ii.hsn_code, ii.gst_rate
                ORDER BY ii.hsn_code, ii.gst_rate
                """, f.start(), f.end(), f.customerId(), f.customerId())) {
            hsnRows.add(Arrays.asList(Db.text(row.get("hsn_code")) == null ? "—" : Db.text(row.get("hsn_code")),
                    Db.text(row.get("description")), Db.text(row.get("unit")), Db.money(row.get("qty")),
                    Db.money(row.get("gst_rate")), Db.money(row.get("taxable")), Db.money(row.get("tax"))));
        }
        var hsnColumns = Report.columns("HSN", TEXT, "Description", TEXT, "UQC", TEXT, "Quantity", QUANTITY,
                "GST rate", PERCENT, "Taxable value", MONEY, "Total tax", MONEY);
        Section hsn = new Section("HSN summary (GSTR-1 table 12)",
                "Invoices only. Quantities are in each product's unit of quantity code.",
                hsnColumns, hsnRows, Report.totals(hsnColumns, hsnRows, 3, 5, 6));

        return new Built(List.of(tables, threeB, hsn), List.of(
                "This summary is prepared from the invoice and credit note records. It is not a GST return and the system "
                        + "does not file one. Check the figures against your books before you enter them in the GST portal.",
                "B2CL is the inter-state invoice value above Rs 2,50,000 to a buyer without a GSTIN. Invoices issued to "
                        + "buyers without a GSTIN below that value are B2CS."));
    }

    private static String key(Map<String, Object> row) {
        return row.get("category") + "|" + row.get("gst_rate");
    }

    static String tableFor(String category, boolean credit) {
        if (credit) {
            return "B2B".equals(category) ? "9B (credit notes, registered)" : "9C (credit notes, unregistered)";
        }
        return switch (category) {
            case "B2B" -> "4A (B2B invoices)";
            case "B2CL" -> "5 (B2C large)";
            default -> "7 (B2C small)";
        };
    }

    static String label(String category) {
        return switch (category) {
            case "B2B" -> "Registered buyers (B2B)";
            case "B2CL" -> "Unregistered buyers, inter-state, above Rs 2.5 lakh (B2CL)";
            default -> "Unregistered buyers (B2CS)";
        };
    }

    /** Totals for one category and rate. */
    private record Rate(String category, BigDecimal rate, long documents, BigDecimal taxable, BigDecimal cgst,
                        BigDecimal sgst, BigDecimal igst) {

        static Rate of(Map<String, Object> row) {
            return new Rate(Db.text(row.get("category")), Db.money(row.get("gst_rate")), Db.count(row.get("documents")),
                    Db.money(row.get("taxable")), Db.money(row.get("cgst")), Db.money(row.get("sgst")),
                    Db.money(row.get("igst")));
        }

        BigDecimal tax() {
            return cgst.add(sgst).add(igst);
        }
    }
}
