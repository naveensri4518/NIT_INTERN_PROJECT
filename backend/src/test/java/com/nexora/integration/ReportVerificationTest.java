package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.RoleCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Report figures checked against the records they are built from. Each expected value comes from a transaction or
 * balance endpoint (invoices, credit notes, payments, purchases, stock balances, the ledger, production runs), so a
 * report that drifts from the stored data fails here.
 */
class ReportVerificationTest extends AbstractApiTest {

    // ----- Sales and receivables -----------------------------------------------

    @Test
    void salesRegisterAndReceivablesMatchTheInvoiceAndPaymentRecords() {
        long first = issueInvoice(createApprovedOrder());
        long second = issueInvoice(createApprovedOrder());

        // One credit note: the first unit of the first invoice's first line.
        JsonNode firstInvoice = invoice(first);
        JsonNode line = firstInvoice.get("lines").get(0);
        JsonNode note = expect(call(admin(), HttpMethod.POST, "/api/invoices/" + first + "/credit-notes", Map.of(
                "reason", "Damaged in transit", "creditNoteDate", today().toString(),
                "lines", List.of(Map.of("invoiceItemId", line.get("id").asLong(),
                        "quantity", new BigDecimal("1"))))), 201);

        // A payment of 50 against the second invoice.
        expect(call(admin(), HttpMethod.POST, "/api/payments", Map.of("customerId", customerId,
                "amount", new BigDecimal("50"), "paymentDate", today().toString(), "mode", "CASH",
                "allocations", List.of(Map.of("invoiceId", second, "amount", new BigDecimal("50"))))), 201);

        List<JsonNode> invoices = customerInvoices();
        BigDecimal invoicedTotal = BigDecimal.ZERO;
        BigDecimal creditedTotal = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal outstanding = BigDecimal.ZERO;
        for (JsonNode invoice : invoices) {
            JsonNode detail = invoice(invoice.get("id").asLong());
            invoicedTotal = invoicedTotal.add(detail.get("grandTotal").decimalValue());
            taxable = taxable.add(detail.get("taxableTotal").decimalValue());
            cgst = cgst.add(detail.get("cgstTotal").decimalValue());
            sgst = sgst.add(detail.get("sgstTotal").decimalValue());
            outstanding = outstanding.add(detail.get("outstanding").decimalValue());
            for (JsonNode creditNote : detail.get("creditNotes")) {
                creditedTotal = creditedTotal.add(creditNote.get("grandTotal").decimalValue());
            }
        }
        assertTrue(creditedTotal.compareTo(note.get("grandTotal").decimalValue()) >= 0,
                "the credit note just issued is in the customer's credit notes");

        // Monthly sales register, for this customer only.
        JsonNode register = report("sales-register", "customerId=" + customerId);
        JsonNode registerSection = section(register, "Monthly sales register");
        assertDecimal(invoices.size(), total(registerSection, "Invoices"));
        assertDecimal(taxable, total(registerSection, "Taxable value"));
        assertDecimal(cgst, total(registerSection, "CGST"));
        assertDecimal(sgst, total(registerSection, "SGST"));
        assertDecimal(invoicedTotal, total(registerSection, "Invoice total"));
        assertDecimal(creditedTotal, total(registerSection, "Credit note total"));
        assertDecimal(invoicedTotal.subtract(creditedTotal), total(registerSection, "Net invoiced"));

        // Outstanding receivables: as the receivables screen computes them.
        JsonNode outstandingSection = section(report("outstanding-receivables", "customerId=" + customerId),
                "Outstanding receivables");
        assertDecimal(outstanding, total(outstandingSection, "Outstanding"));
        assertDecimal(receivablesOutstanding(), total(outstandingSection, "Outstanding"));

        // Ageing totals agree with the outstanding report, in every case.
        JsonNode ageing = section(report("receivables-ageing", "customerId=" + customerId), "Receivables ageing");
        assertDecimal(outstanding, total(ageing, "Total outstanding"));

        // Collections: the payment record is the source.
        BigDecimal received = BigDecimal.ZERO;
        BigDecimal applied = BigDecimal.ZERO;
        for (JsonNode payment : customerPayments()) {
            received = received.add(payment.get("amount").decimalValue());
            for (JsonNode allocation : payment.get("allocations")) {
                applied = applied.add(allocation.get("amount").decimalValue());
            }
        }
        JsonNode collections = report("customer-collections", "customerId=" + customerId);
        JsonNode byCustomer = section(collections, "By customer");
        assertDecimal(received, total(byCustomer, "Received"));
        assertDecimal(applied, total(byCustomer, "Applied to invoices"));
    }

    @Test
    void customerSalesAndProductSalesAgreeWithTheRegister() {
        issueInvoice(createApprovedOrder());
        JsonNode register = section(report("sales-register", "customerId=" + customerId), "Monthly sales register");
        JsonNode customer = section(report("customer-sales", "customerId=" + customerId), "Customer-wise sales");
        assertDecimal(total(register, "Invoice total"), total(customer, "Invoice total"));
        assertDecimal(total(register, "Credit note total"), total(customer, "Credit note total"));

        JsonNode product = section(report("product-sales", "customerId=" + customerId + "&productId=" + productId),
                "Product-wise sales");
        assertDecimal(total(register, "Invoice total"), total(product, "Invoice total"));
    }

    @Test
    void gstSummaryTotalsMatchInvoiceTaxAndHsnTaxableValue() {
        issueInvoice(createApprovedOrder());
        List<JsonNode> invoices = customerInvoices();
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (JsonNode invoice : invoices) {
            for (JsonNode line : invoice(invoice.get("id").asLong()).get("lines")) {
                taxable = taxable.add(line.get("taxableAmount").decimalValue());
                tax = tax.add(line.get("cgstAmount").decimalValue()).add(line.get("sgstAmount").decimalValue())
                        .add(line.get("igstAmount").decimalValue());
            }
        }
        JsonNode gst = report("gst-outward-summary", "customerId=" + customerId);
        assertDecimal(taxable, total(section(gst, "HSN summary (GSTR-1 table 12)"), "Taxable value"));
        assertDecimal(tax, total(section(gst, "HSN summary (GSTR-1 table 12)"), "Total tax"));
        assertTrue(gst.get("notes").toString().contains("not a GST return"),
                "the GST report says it is not a return");
    }

    // ----- Stock ---------------------------------------------------------------

    @Test
    void finishedGoodsClosingEqualsBalanceAndLedgerRunsToTheSameBalance() {
        createApprovedOrder();
        JsonNode balance = balanceOf("FINISHED_PRODUCT", productId);
        JsonNode summary = section(report("finished-goods-stock", "productId=" + productId),
                "Finished goods stock summary");
        JsonNode row = rowWhere(summary, "Code", balance.get("code").asText());
        assertDecimal(balance.get("balanceQuantity").decimalValue(), cell(summary, row, "Closing"));
        assertDecimal(balance.get("balanceQuantity").decimalValue(),
                row.get(summary.get("columns").size() - 1).decimalValue());

        // The ledger, filtered to this product, ends at the balance.
        JsonNode ledger = section(report("stock-ledger", "productId=" + productId), "Stock ledger");
        List<JsonNode> rows = rows(ledger);
        assertTrue(!rows.isEmpty(), "the ledger lists the product's movements");
        int balanceColumn = indexOf(ledger, "Balance after");
        assertDecimal(balance.get("balanceQuantity").decimalValue(), rows.get(rows.size() - 1).get(balanceColumn).decimalValue());
    }

    @Test
    void rawMaterialStockClosingMatchesTheBalanceAfterPurchasesAndUse() {
        long supplier = newSupplier();
        JsonNode receipt = purchase(supplier, rawMaterialId, "10", "45", kgUnitId);
        expect(call(admin(), HttpMethod.POST, "/api/purchases/" + receipt.get("id").asLong() + "/receive", null), 200);

        JsonNode balance = balanceOf("RAW_MATERIAL", rawMaterialId);
        JsonNode summary = section(report("raw-material-stock", "customerId=" + customerId),
                "Raw material stock summary");
        JsonNode row = rowWhere(summary, "Code", balance.get("code").asText());
        assertDecimal(balance.get("balanceQuantity").decimalValue(), cell(summary, row, "Closing"));
        // The value is present and not negative. The valuation itself is covered by WeightedAverageCostingTest.
        BigDecimal value = cell(summary, row, "Value at closing");
        assertTrue(value != null && value.signum() >= 0, "closing value is a non-negative amount");
    }

    @Test
    void purchaseRegisterMatchesTheReceivedPurchase() {
        long supplier = newSupplier();
        JsonNode receipt = purchase(supplier, rawMaterialId, "4", "30", kgUnitId);
        expect(call(admin(), HttpMethod.POST, "/api/purchases/" + receipt.get("id").asLong() + "/receive", null), 200);

        JsonNode register = report("purchase-register", "supplierId=" + supplier);
        JsonNode headers = section(register, "Purchases");
        assertEquals(1, rows(headers).size());
        assertDecimal(receipt.get("grandTotal").decimalValue(), total(headers, "Total"));
        assertDecimal(receipt.get("taxableTotal").decimalValue(), total(headers, "Taxable value"));
    }

    // ----- Production ----------------------------------------------------------

    @Test
    void consumptionAndYieldMatchTheRunAndTheLedger() {
        long bom = bomFor(productId, rawMaterialId, "2", "10");
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "RAW_MATERIAL",
                "itemId", rawMaterialId, "quantity", new BigDecimal("100"), "reason", "Stock for report check")), 201);
        long run = expect(call(admin(), HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal("1"), "runDate", today().toString(), "supervisorName", "Shift B")), 201)
                .get("id").asLong();
        JsonNode runDetail = expect(call(admin(), HttpMethod.GET, "/api/production-runs/" + run, null), 200);
        expect(call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete", Map.of(
                "goodOutput", new BigDecimal("8"), "labourExpense", new BigDecimal("0"),
                "gasPowerExpense", new BigDecimal("0"), "lines", actualsFor(run, "2.5"))), 200);

        // Actual issued in the consumption report equals what the ledger shows was issued.
        JsonNode consumption = section(report("planned-vs-actual-consumption", "productId=" + productId),
                "Planned and actual by run");
        JsonNode line = rowWhereBoth(consumption, runDetail.get("runNo").asText(),
                balanceOf("RAW_MATERIAL", rawMaterialId).get("code").asText());
        assertDecimal(new BigDecimal("2.5"), cell(consumption, line, "Actual issued"));
        assertDecimal(new BigDecimal("2"), cell(consumption, line, "Planned"));
        // The ledger rows posted by this run only, identified by the run number on each row.
        BigDecimal issuedInLedger = BigDecimal.ZERO;
        for (JsonNode entry : expect(call(admin(), HttpMethod.GET,
                "/api/inventory/ledger?itemType=RAW_MATERIAL&itemId=" + rawMaterialId + "&size=200", null), 200)
                .get("content")) {
            String type = entry.get("movementType").asText();
            boolean thisRun = runDetail.get("runNo").asText().equals(entry.get("sourceDocumentNo").asText());
            if (thisRun && (type.equals("PRODUCTION_ISSUE") || type.equals("PRODUCTION_WASTAGE"))) {
                issuedInLedger = issuedInLedger.add(entry.get("quantityOut").decimalValue());
            }
        }
        assertDecimal(issuedInLedger, cell(consumption, line, "Actual issued"));

        // Yield: good output 8 over expected 10 is 80%.
        JsonNode yield = section(report("yield-and-wastage", "productId=" + productId), "Yield by product");
        JsonNode productRow = rowWhere(yield, "SKU", runDetail.get("productSku").asText());
        assertDecimal(new BigDecimal("80.00"), cell(yield, productRow, "Yield %"));
    }

    @Test
    void costPerPacketReportAgreesWithTheStoredRunCost() {
        long bom = bomFor(productId, rawMaterialId, "2", "10");
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "RAW_MATERIAL",
                "itemId", rawMaterialId, "quantity", new BigDecimal("100"), "reason", "Stock for cost check")), 201);
        long run = expect(call(admin(), HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal("1"), "runDate", today().toString(), "supervisorName", "Shift C")), 201)
                .get("id").asLong();
        JsonNode detail = expect(call(admin(), HttpMethod.GET, "/api/production-runs/" + run, null), 200);
        expect(call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete", Map.of(
                "goodOutput", new BigDecimal("8"), "labourExpense", new BigDecimal("100"),
                "gasPowerExpense", new BigDecimal("20"), "lines", actualsFor(run, "2"))), 200);

        JsonNode stored = expect(call(admin(), HttpMethod.GET, "/api/costing/runs/" + run, null), 200)
                .get("summary");
        JsonNode report = section(report("cost-per-packet", "productId=" + productId), "Run cost");
        JsonNode row = rowWhere(report, "Run", detail.get("runNo").asText());
        assertDecimal(stored.get("totalRunCost").decimalValue(), cell(report, row, "Total run cost"));
        assertDecimal(stored.get("costPerPacket").decimalValue(), cell(report, row, "Cost per packet"));
        assertDecimal(new BigDecimal("120.00"), cell(report, row, "Overheads"));
    }

    // ----- Helpers -------------------------------------------------------------

    private String admin() {
        return token(RoleCode.ADMIN);
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        return body(result);
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private long issueInvoice(long order) {
        return expect(call(admin(), HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201)
                .get("id").asLong();
    }

    private JsonNode invoice(long id) {
        return expect(call(admin(), HttpMethod.GET, "/api/invoices/" + id, null), 200);
    }

    /** Non-cancelled invoices of the fixture customer, from the invoice list. */
    private List<JsonNode> customerInvoices() {
        List<JsonNode> invoices = new ArrayList<>();
        for (JsonNode invoice : expect(call(admin(), HttpMethod.GET,
                "/api/invoices?customerId=" + customerId + "&size=500", null), 200).get("content")) {
            if (!"CANCELLED".equals(invoice.get("status").asText())) {
                invoices.add(invoice);
            }
        }
        return invoices;
    }

    private BigDecimal receivablesOutstanding() {
        JsonNode receivables = expect(call(admin(), HttpMethod.GET, "/api/receivables", null), 200);
        for (JsonNode customer : receivables.get("customers")) {
            if (customer.get("customerId").asLong() == customerId) {
                return customer.get("outstanding").decimalValue();
            }
        }
        return BigDecimal.ZERO;
    }

    private List<JsonNode> customerPayments() {
        List<JsonNode> payments = new ArrayList<>();
        for (JsonNode payment : expect(call(admin(), HttpMethod.GET,
                "/api/payments?customerId=" + customerId + "&status=ACTIVE&size=500", null), 200).get("content")) {
            payments.add(payment);
        }
        return payments;
    }

    private JsonNode balanceOf(String type, long itemId) {
        for (JsonNode row : expect(call(admin(), HttpMethod.GET, "/api/inventory/balances?itemType=" + type, null), 200)) {
            if (row.get("itemId").asLong() == itemId) {
                return row;
            }
        }
        throw new AssertionError("no balance for " + type + " " + itemId);
    }

    private long newSupplier() {
        return expect(call(admin(), HttpMethod.POST, "/api/suppliers", supplierBody()), 201).get("id").asLong();
    }

    private JsonNode purchase(long supplier, long itemId, String quantity, String price, long unitId) {
        Map<String, Object> line = Map.of("itemType", "RAW_MATERIAL", "itemId", itemId,
                "quantity", new BigDecimal(quantity), "unitId", unitId,
                "unitPrice", new BigDecimal(price), "gstRate", 0);
        return expect(call(admin(), HttpMethod.POST, "/api/purchases", Map.of("supplierId", supplier,
                "supplierInvoiceNo", unique("RPT"), "purchaseDate", today().toString(), "items", List.of(line))), 201);
    }

    /** A BOM with one raw material and one packaging line, activated. Packaging stock is added so runs can consume it. */
    private long bomFor(long product, long rawMaterial, String quantity, String batchOutput) {
        long packaging = newPackaging();
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "PACKAGING_MATERIAL",
                "itemId", packaging, "quantity", new BigDecimal("100"), "reason", "Packaging for report check")), 201);
        long bom = expect(call(admin(), HttpMethod.POST, "/api/boms", Map.of("productId", product,
                "batchOutputQuantity", new BigDecimal(batchOutput), "items", List.of(
                        Map.of("itemType", "RAW_MATERIAL", "itemId", rawMaterial, "quantity", new BigDecimal(quantity),
                                "wastagePercent", BigDecimal.ZERO),
                        Map.of("itemType", "PACKAGING_MATERIAL", "itemId", packaging, "quantity", new BigDecimal("1"),
                                "wastagePercent", BigDecimal.ZERO)))), 201).get("id").asLong();
        expect(call(admin(), HttpMethod.POST, "/api/boms/" + bom + "/activate", null), 200);
        return bom;
    }

    private long newPackaging() {
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("unitId", units.findByCode("NOS").orElseThrow().getId());
        return expect(call(admin(), HttpMethod.POST, "/api/packaging-materials", body), 201).get("id").asLong();
    }

    /** Actual issue of every run line: the given quantity for the raw material, the planned quantity for the rest. */
    private List<Map<String, Object>> actualsFor(long run, String rawActual) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (JsonNode line : expect(call(admin(), HttpMethod.GET, "/api/production-runs/" + run, null), 200)
                .get("lines")) {
            boolean raw = "RAW_MATERIAL".equals(line.get("itemType").asText())
                    && line.get("itemId").asLong() == rawMaterialId;
            BigDecimal issued = raw ? new BigDecimal(rawActual) : line.get("plannedQuantity").decimalValue();
            lines.add(Map.of("lineId", line.get("id").asLong(), "actualIssued", issued,
                    "damagedQuantity", BigDecimal.ZERO));
        }
        return lines;
    }

    /** The row for one run and one material code. */
    private static JsonNode rowWhereBoth(JsonNode section, String runNo, String materialCode) {
        int run = indexOf(section, "Run");
        int code = indexOf(section, "Code");
        for (JsonNode row : section.get("rows")) {
            if (runNo.equals(row.get(run).asText()) && materialCode.equals(row.get(code).asText())) {
                return row;
            }
        }
        throw new AssertionError("no row for run " + runNo + " and material " + materialCode);
    }

    private JsonNode report(String slug, String query) {
        return expect(call(admin(), HttpMethod.GET, "/api/reports/" + slug + "?" + query, null), 200);
    }

    private static JsonNode section(JsonNode report, String title) {
        for (JsonNode section : report.get("sections")) {
            if (title.equals(section.get("title").asText())) {
                return section;
            }
        }
        throw new AssertionError("no section " + title);
    }

    private static int indexOf(JsonNode section, String label) {
        JsonNode columns = section.get("columns");
        for (int i = 0; i < columns.size(); i++) {
            if (label.equals(columns.get(i).get("label").asText())) {
                return i;
            }
        }
        throw new AssertionError("no column " + label);
    }

    /** The total row of a section, read in the named column. */
    private static BigDecimal total(JsonNode section, String label) {
        JsonNode totals = section.get("totals");
        assertTrue(totals != null && !totals.isNull(), "section has a total row");
        JsonNode value = totals.get(indexOf(section, label));
        return value == null || value.isNull() ? BigDecimal.ZERO : value.decimalValue();
    }

    private static List<JsonNode> rows(JsonNode section) {
        List<JsonNode> rows = new ArrayList<>();
        section.get("rows").forEach(rows::add);
        return rows;
    }

    /** The first row whose named column holds the given text. */
    private static JsonNode rowWhere(JsonNode section, String label, String value) {
        int column = indexOf(section, label);
        for (JsonNode row : section.get("rows")) {
            if (value.equals(row.get(column).asText())) {
                return row;
            }
        }
        throw new AssertionError("no row with " + label + " = " + value);
    }

    private static BigDecimal cell(JsonNode section, JsonNode row, String label) {
        JsonNode value = row.get(indexOf(section, label));
        return value == null || value.isNull() ? null : value.decimalValue();
    }

    private static void assertDecimal(BigDecimal expected, BigDecimal actual) {
        assertEquals(0, expected.compareTo(actual), () -> "expected " + expected + " but was " + actual);
    }

    private static void assertDecimal(int expected, BigDecimal actual) {
        assertDecimal(BigDecimal.valueOf(expected), actual);
    }

    private static void assertDecimal(BigDecimal expected, JsonNode actual) {
        assertDecimal(expected, actual.decimalValue());
    }
}
