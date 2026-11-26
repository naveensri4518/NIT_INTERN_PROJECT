package com.nexora.report;

import static com.nexora.report.Report.Kind.DATE;
import static com.nexora.report.Report.Kind.MONEY;
import static com.nexora.report.Report.Kind.PERCENT;
import static com.nexora.report.Report.Kind.QUANTITY;
import static com.nexora.report.Report.Kind.TEXT;

import com.nexora.report.Report.Built;
import com.nexora.report.Report.Section;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Purchase register. Only received purchases are included, because only those have posted stock. */
@Component
public class PurchaseReports {

    private final JdbcTemplate jdbc;

    public PurchaseReports(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Built purchaseRegister(ReportFilter f) {
        List<List<Object>> headers = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.purchase_no, p.purchase_date, p.supplier_invoice_no, s.name AS supplier_name, s.gstin,
                       p.taxable_total, p.tax_total, p.grand_total
                FROM purchases p
                JOIN suppliers s ON s.id = p.supplier_id
                WHERE p.status = 'RECEIVED' AND p.purchase_date BETWEEN ? AND ?
                  AND (? IS NULL OR p.supplier_id = ?)
                ORDER BY p.purchase_date, p.id
                """, f.start(), f.end(), f.supplierId(), f.supplierId())) {
            headers.add(Arrays.asList(Db.text(row.get("purchase_no")), Db.date(row.get("purchase_date")),
                    Db.text(row.get("supplier_invoice_no")), Db.text(row.get("supplier_name")), Db.text(row.get("gstin")),
                    Db.money(row.get("taxable_total")), Db.money(row.get("tax_total")), Db.money(row.get("grand_total"))));
        }
        var headerColumns = Report.columns("Purchase", TEXT, "Date", DATE, "Supplier invoice", TEXT, "Supplier", TEXT,
                "Supplier GSTIN", TEXT, "Taxable value", MONEY, "Tax", MONEY, "Total", MONEY);
        Section headerSection = new Section("Purchases", "Only received purchases are listed.", headerColumns, headers,
                Report.totals(headerColumns, headers, 5, 6, 7));

        List<List<Object>> lines = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.purchase_no, p.purchase_date, s.name AS supplier_name,
                       CASE WHEN pi.raw_material_id IS NOT NULL THEN 'RAW_MATERIAL' ELSE 'PACKAGING_MATERIAL' END AS item_type,
                       COALESCE(rm.code, pm.code) AS code, COALESCE(rm.name, pm.name) AS name, u.code AS unit,
                       pi.quantity, pi.unit_price, pi.gst_rate, pi.taxable_amount, pi.tax_amount, pi.line_total
                FROM purchase_items pi
                JOIN purchases p ON p.id = pi.purchase_id
                JOIN suppliers s ON s.id = p.supplier_id
                JOIN units_of_measure u ON u.id = pi.unit_id
                LEFT JOIN raw_materials rm ON rm.id = pi.raw_material_id
                LEFT JOIN packaging_materials pm ON pm.id = pi.packaging_material_id
                WHERE p.status = 'RECEIVED' AND p.purchase_date BETWEEN ? AND ?
                  AND (? IS NULL OR p.supplier_id = ?)
                  AND (? IS NULL OR (CASE WHEN pi.raw_material_id IS NOT NULL THEN 'RAW_MATERIAL'
                                          ELSE 'PACKAGING_MATERIAL' END) = ?)
                ORDER BY p.purchase_date, p.id, pi.id
                """, f.start(), f.end(), f.supplierId(), f.supplierId(), f.transactionType(), f.transactionType())) {
            lines.add(Arrays.asList(Db.text(row.get("purchase_no")), Db.date(row.get("purchase_date")),
                    Db.text(row.get("supplier_name")), Db.text(row.get("item_type")), Db.text(row.get("code")),
                    Db.text(row.get("name")), Db.text(row.get("unit")), Db.money(row.get("quantity")),
                    Db.money(row.get("unit_price")), Db.money(row.get("gst_rate")), Db.money(row.get("taxable_amount")),
                    Db.money(row.get("tax_amount")), Db.money(row.get("line_total"))));
        }
        var lineColumns = Report.columns("Purchase", TEXT, "Date", DATE, "Supplier", TEXT, "Type", TEXT, "Code", TEXT,
                "Material", TEXT, "Unit", TEXT, "Quantity", QUANTITY, "Rate", MONEY, "GST %", PERCENT,
                "Taxable value", MONEY, "Tax", MONEY, "Line total", MONEY);
        Section lineSection = new Section("Purchase lines",
                "Rate is the taxable unit price, before GST. Input tax credit eligibility is not decided here.",
                lineColumns, lines, Report.totals(lineColumns, lines, 10, 11, 12));

        return new Built(List.of(headerSection, lineSection), List.of(
                "Use the tax columns for GSTR-3B table 4 after checking each supplier's invoices in GSTR-2B."));
    }
}
