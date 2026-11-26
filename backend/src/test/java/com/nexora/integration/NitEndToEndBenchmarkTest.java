package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.RoleCode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The NIT internship benchmark, end to end through the public API, in the order of the problem statement.
 *
 * <p>The brief gives the purchase and the production quantities. The expected balances (flour 120 kg, oil 19.5 L,
 * pouches 306, cartons 21, 238 packets) imply opening balances, which the brief does not list. They are set here as
 * opening stock: flour 100 kg at ₹42, oil 30 L at ₹140, spice mix 10 kg at ₹200, pouches 500 at ₹2.50, cartons 30 at
 * ₹15, and finished goods 50 packets. Every other figure is checked exactly as the brief states it.
 *
 * <p>Invoice numbering is checked on a second customer, so Retailer A's reports keep the brief's figures exactly.
 * Each run uses new items, customers and salesmen, so the database can be shared with the other tests.
 */
class NitEndToEndBenchmarkTest extends AbstractApiTest {

    @Test
    void theBenchmarkScenarioHoldsEndToEnd() {
        String admin = token(RoleCode.ADMIN);
        String production = token(RoleCode.PRODUCTION);
        String auditor = token(RoleCode.AUDITOR);
        String salesmanA = tokenFor(newAccount(RoleCode.SALESMAN));
        String salesmanB = tokenFor(newAccount(RoleCode.SALESMAN));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

        // ----- Set-up: masters and opening balances -------------------------------
        long supplier = expect(call(admin, HttpMethod.POST, "/api/suppliers", supplierBody()), 201).get("id").asLong();
        long litre = units.findByCode("L").orElseThrow().getId();
        long nos = units.findByCode("NOS").orElseThrow().getId();
        JsonNode flour = material("RAW_MATERIAL", kgUnitId);
        JsonNode oil = material("RAW_MATERIAL", litre);
        JsonNode spice = material("RAW_MATERIAL", kgUnitId);
        JsonNode pouch = material("PACKAGING_MATERIAL", nos);
        JsonNode carton = material("PACKAGING_MATERIAL", nos);
        long product = murukku();
        long flourId = flour.get("id").asLong();
        long oilId = oil.get("id").asLong();
        long spiceId = spice.get("id").asLong();
        long pouchId = pouch.get("id").asLong();
        long cartonId = carton.get("id").asLong();

        adjust(admin, "RAW_MATERIAL", flourId, "100", "42");
        adjust(admin, "RAW_MATERIAL", oilId, "30", "140");
        adjust(admin, "RAW_MATERIAL", spiceId, "10", "200");
        adjust(admin, "PACKAGING_MATERIAL", pouchId, "500", "2.50");
        adjust(admin, "PACKAGING_MATERIAL", cartonId, "30", "15");
        adjust(admin, "FINISHED_PRODUCT", product, "50", null);

        // ----- STEP 1: purchase 60 kg flour at ₹45/kg ---------------------------
        JsonNode purchase = expect(call(admin, HttpMethod.POST, "/api/purchases", Map.of("supplierId", supplier,
                "supplierInvoiceNo", unique("NIT"), "purchaseDate", today.toString(), "items", List.of(Map.of(
                        "itemType", "RAW_MATERIAL", "itemId", flourId,
                        "quantity", new BigDecimal("60"), "unitId", kgUnitId,
                        "unitPrice", new BigDecimal("45"), "gstRate", 0)))), 201);
        assertDecimal("2700", purchase.get("taxableTotal").decimalValue());
        expect(call(admin, HttpMethod.POST, "/api/purchases/" + purchase.get("id").asLong() + "/receive", null), 200);
        assertDecimal("160", balance(admin, "RAW_MATERIAL", flourId));

        // ----- BOM and STEP 2: produce Murukku 200 g ---------------------------
        long bom = expect(call(admin, HttpMethod.POST, "/api/boms", Map.of("productId", product,
                "batchOutputQuantity", new BigDecimal("200"), "items", List.of(
                        line("RAW_MATERIAL", flourId, "40"),
                        line("RAW_MATERIAL", oilId, "10"),
                        line("RAW_MATERIAL", spiceId, "1.2"),
                        line("PACKAGING_MATERIAL", pouchId, "200"),
                        line("PACKAGING_MATERIAL", cartonId, "10")))), 201).get("id").asLong();
        expect(call(admin, HttpMethod.POST, "/api/boms/" + bom + "/activate", null), 200);

        long run = createRun(production, bom, today);
        JsonNode planned = runDetail(production, run);
        assertDecimal("200", planned.get("expectedOutput").decimalValue());

        // Issue 40 kg flour, 10.5 L oil, 1.2 kg spice. Pouches: 194 issued, 6 damaged. Cartons: 9 used. Good: 188.
        JsonNode completed = expect(call(production, HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completion("188", "1200", "600", actuals(planned, Map.of(
                        flourId, "40", oilId, "10.5", spiceId, "1.2", pouchId, "194", cartonId, "9"),
                        Map.of(pouchId, "6")))), 200);
        assertEquals("COMPLETED", completed.get("status").asText());

        // Stock after production.
        assertDecimal("120", balance(admin, "RAW_MATERIAL", flourId));
        assertDecimal("19.5", balance(admin, "RAW_MATERIAL", oilId));
        assertDecimal("306", balance(admin, "PACKAGING_MATERIAL", pouchId));
        assertDecimal("21", balance(admin, "PACKAGING_MATERIAL", cartonId));
        assertDecimal("238", balance(admin, "FINISHED_PRODUCT", product));

        // Variances: yield −6 %, oil +5 %, flour 0 %.
        assertDecimal("-6", completed.get("yieldVariancePct").decimalValue());
        assertTrue(completed.get("flagged").asBoolean());
        assertDecimal("5", lineOf(completed, oilId).get("consumptionVariancePct").decimalValue());
        assertTrue(lineOf(completed, oilId).get("consumptionAlert").asBoolean());
        assertDecimal("0", lineOf(completed, flourId).get("consumptionVariancePct").decimalValue());

        // Each posting appears exactly once in the ledger.
        assertEquals(1, ledgerRows(admin, "RAW_MATERIAL", flourId, "PRODUCTION_ISSUE", run));
        assertEquals(1, ledgerRows(admin, "PACKAGING_MATERIAL", pouchId, "PRODUCTION_WASTAGE", run));
        assertEquals(1, ledgerRows(admin, "FINISHED_PRODUCT", product, "PRODUCTION_OUTPUT", run));

        // ----- Costing: 3,435 raw, 620 packaging, 1,800 overheads ---------------
        JsonNode cost = expect(call(admin, HttpMethod.GET, "/api/costing/runs/" + run, null), 200);
        assertDecimal("3435.00", cost.get("summary").get("rawMaterialCost").decimalValue());
        assertDecimal("620.00", cost.get("summary").get("packagingCost").decimalValue());
        assertDecimal("5855.00", cost.get("summary").get("totalRunCost").decimalValue());
        assertDecimal("31.1436", cost.get("summary").get("costPerPacket").decimalValue());
        assertDecimal("1200", cost.get("labourCost").decimalValue());
        assertDecimal("600", cost.get("gasCost").decimalValue());

        // ----- STEP 4: Salesman A submits 150 packets for Retailer A (Tamil Nadu) ---
        long retailer = customer("RETAILER", "Tamil Nadu", "33");
        long distributor = customer("DISTRIBUTOR", "Karnataka", "29");
        JsonNode quote = expect(call(salesmanA, HttpMethod.GET,
                "/api/sales/products?customerId=" + retailer + "&q=" + sku(product), null), 200).get(0);
        assertDecimal("50", quote.get("unitPrice").decimalValue());
        JsonNode orderA = expect(call(salesmanA, HttpMethod.POST, "/api/sales-orders",
                order(retailer, product, "150", today)), 201);
        assertEquals("SUBMITTED", orderA.get("status").asText());
        assertDecimal("7875", orderA.get("grandTotal").decimalValue());
        long a = orderA.get("id").asLong();

        // ----- STEP 5: admin approves, invoices and dispatches A ----------------
        expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + a + "/approve", null), 200);
        JsonNode invoiceA = expect(call(admin, HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", a)), 201);
        assertEquals("ISSUED", invoiceA.get("status").asText());
        assertDecimal("7500", invoiceA.get("taxableTotal").decimalValue());
        assertDecimal("187.50", invoiceA.get("cgstTotal").decimalValue());
        assertDecimal("187.50", invoiceA.get("sgstTotal").decimalValue());
        assertDecimal("0", invoiceA.get("igstTotal").decimalValue());
        assertDecimal("7875", invoiceA.get("grandTotal").decimalValue());
        assertDecimal("7875", invoiceA.get("outstanding").decimalValue());
        assertTrue(invoiceA.get("invoiceNo").asText().matches("INV/\\d{4}-\\d{2}/\\d{4}"),
                "invoice number has the financial year format");

        long invoiceAId = invoiceA.get("id").asLong();
        long invoiceALine = invoiceA.get("lines").get(0).get("id").asLong();
        JsonNode dispatchA = expect(call(admin, HttpMethod.POST, "/api/dispatches", Map.of("invoiceId", invoiceAId,
                "dispatchDate", today.toString(), "items", List.of(Map.of("invoiceItemId", invoiceALine,
                        "quantity", new BigDecimal("150"))))), 201);
        assertEquals("DISPATCHED", dispatchA.get("status").asText());
        assertDecimal("88", balance(admin, "FINISHED_PRODUCT", product));
        assertEquals("DISPATCHED", order(a, admin).get("status").asText());

        // ----- STEP 6: Salesman B submits 120 packets for Distributor B (Karnataka) -----
        long b = expect(call(salesmanB, HttpMethod.POST, "/api/sales-orders", order(distributor, product, "120", today)),
                201).get("id").asLong();
        JsonNode availability = expect(call(admin, HttpMethod.GET, "/api/sales-orders/" + b + "/availability", null), 200);
        assertFalse(availability.get("sufficient").asBoolean());
        JsonNode shortLine = availability.get("lines").get(0);
        assertDecimal("88", shortLine.get("onHand").decimalValue());
        assertDecimal("88", shortLine.get("available").decimalValue());
        assertDecimal("32", shortLine.get("shortage").decimalValue());
        // The shortage is refused at approval, so B's 120 cannot go out silently.
        assertEquals(422, status(admin, HttpMethod.POST, "/api/sales-orders/" + b + "/approve", null));
        assertEquals("SUBMITTED", order(b, admin).get("status").asText());

        // ----- STEP 7: ₹4,000 received from Retailer A -----------------------------
        JsonNode payment = expect(call(admin, HttpMethod.POST, "/api/payments", Map.of("customerId", retailer,
                "amount", new BigDecimal("4000"), "paymentDate", today.toString(), "mode", "CASH",
                "allocations", List.of(Map.of("invoiceId", invoiceAId, "amount", new BigDecimal("4000"))))), 201);
        assertDecimal("4000", payment.get("amount").decimalValue());
        JsonNode afterPayment = invoice(admin, invoiceAId);
        assertDecimal("3875", afterPayment.get("outstanding").decimalValue());
        assertEquals("PARTIALLY_PAID", afterPayment.get("status").asText());

        // ----- Failed transactions roll back completely --------------------------
        assertEquals(422, status(admin, HttpMethod.POST, "/api/dispatches", Map.of("invoiceId", invoiceAId,
                "dispatchDate", today.toString(), "items", List.of(Map.of("invoiceItemId", invoiceALine,
                        "quantity", new BigDecimal("1"))))));
        assertDecimal("88", balance(admin, "FINISHED_PRODUCT", product));
        assertEquals(1, dispatchCount(admin, invoiceAId));

        assertEquals(422, status(admin, HttpMethod.POST, "/api/payments", Map.of("customerId", retailer,
                "amount", new BigDecimal("10000"), "paymentDate", today.toString(), "mode", "CASH",
                "allocations", List.of(Map.of("invoiceId", invoiceAId, "amount", new BigDecimal("10000"))))));
        assertDecimal("3875", invoice(admin, invoiceAId).get("outstanding").decimalValue());
        assertEquals(1, paymentCount(admin, retailer));

        // Insufficient carton stock: the whole completion is refused, and nothing is posted.
        long second = createRun(production, bom, today);
        JsonNode secondPlan = runDetail(production, second);
        assertEquals(422, status(production, HttpMethod.POST, "/api/production-runs/" + second + "/complete",
                completion("188", "0", "0", actuals(secondPlan, Map.of(
                        flourId, "40", oilId, "10", spiceId, "1.2", pouchId, "200", cartonId, "25"), Map.of()))));
        assertDecimal("21", balance(admin, "PACKAGING_MATERIAL", cartonId));
        assertDecimal("120", balance(admin, "RAW_MATERIAL", flourId));
        assertEquals("PLANNED", runDetail(production, second).get("status").asText());
        assertEquals(0, ledgerRows(admin, "FINISHED_PRODUCT", product, "PRODUCTION_OUTPUT", second));

        // Completing a run a second time posts nothing.
        assertEquals(422, status(production, HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completion("188", "0", "0", actuals(planned, Map.of(
                        flourId, "40", oilId, "10.5", spiceId, "1.2", pouchId, "194", cartonId, "9"),
                        Map.of(pouchId, "6")))));
        assertDecimal("238", balance(admin, "FINISHED_PRODUCT", product).add(new BigDecimal("150")));
        assertEquals(1, ledgerRows(admin, "FINISHED_PRODUCT", product, "PRODUCTION_OUTPUT", run));

        // Invoice numbers run in sequence and never repeat (on a second customer, so Retailer A's figures stay exact).
        long other = customer("RETAILER", "Tamil Nadu", "33");
        JsonNode orderC = expect(call(salesmanA, HttpMethod.POST, "/api/sales-orders", order(other, product, "10", today)),
                201);
        expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + orderC.get("id").asLong() + "/approve", null), 200);
        JsonNode invoiceC = expect(call(admin, HttpMethod.POST, "/api/invoices",
                Map.of("salesOrderId", orderC.get("id").asLong())), 201);
        assertEquals(sequenceOf(invoiceA.get("invoiceNo").asText()) + 1, sequenceOf(invoiceC.get("invoiceNo").asText()));
        assertEquals(409, status(admin, HttpMethod.POST, "/api/invoices",
                Map.of("salesOrderId", orderC.get("id").asLong())));
        assertDecimal("88", balance(admin, "FINISHED_PRODUCT", product));

        // ----- Monthly reports, filtered to Retailer A ----------------------------
        JsonNode register = expect(call(admin, HttpMethod.GET, "/api/reports/sales-register?customerId=" + retailer,
                null), 200);
        JsonNode registerSection = section(register, "Monthly sales register");
        assertDecimal("7875", total(registerSection, "Invoice total"));
        assertDecimal("7500", total(registerSection, "Taxable value"));
        assertDecimal("187.50", total(registerSection, "CGST"));
        assertDecimal("187.50", total(registerSection, "SGST"));
        assertDecimal("0", total(registerSection, "Credit note total"));

        JsonNode gst = expect(call(admin, HttpMethod.GET, "/api/reports/gst-outward-summary?customerId=" + retailer,
                null), 200);
        JsonNode threeB = section(gst, "GSTR-3B table 3.1(a), net of credit notes").get("rows").get(0);
        assertDecimal("7500", threeB.get(1).decimalValue());
        assertDecimal("0", threeB.get(2).decimalValue());
        assertDecimal("375", threeB.get(5).decimalValue());

        JsonNode outstanding = section(expect(call(admin, HttpMethod.GET,
                "/api/reports/outstanding-receivables?customerId=" + retailer, null), 200), "Outstanding receivables");
        assertDecimal("3875", total(outstanding, "Outstanding"));

        JsonNode collections = section(expect(call(admin, HttpMethod.GET,
                "/api/reports/customer-collections?customerId=" + retailer, null), 200), "By customer");
        assertDecimal("4000", total(collections, "Received"));
        assertDecimal("4000", total(collections, "Applied to invoices"));

        JsonNode yield = section(expect(call(admin, HttpMethod.GET,
                "/api/reports/yield-and-wastage?productId=" + product, null), 200), "Yield by product");
        assertDecimal("200", total(yield, "Expected output"));
        assertDecimal("188", total(yield, "Good output"));

        JsonNode costPerPacket = section(expect(call(admin, HttpMethod.GET,
                "/api/reports/cost-per-packet?productId=" + product, null), 200), "Run cost");
        assertDecimal("5855.00", rowValue(costPerPacket, "Total run cost", runNoOf(admin, run)));

        // Exports carry the same figures: Excel is read back, PDF and CSV are checked by content.
        String exportUrl = "/api/reports/sales-register/export?customerId=" + retailer + "&format=";
        byte[] excel = bytes(admin, exportUrl + "xlsx");
        assertTrue(hasNumber(excel, 7875d), "the Excel export holds the invoice total");
        assertTrue(hasNumber(excel, 187.5d), "the Excel export holds the CGST total");
        byte[] pdf = bytes(admin, exportUrl + "pdf");
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
        assertTrue(pdf.length > 1000, "the PDF has content");
        String csv = new String(bytes(admin, exportUrl + "csv"), StandardCharsets.UTF_8);
        assertTrue(csv.contains("7875"), "the CSV export holds the invoice total");

        // ----- Access control -------------------------------------------------------
        assertEquals(403, status(salesmanA, HttpMethod.POST, "/api/sales-orders/" + b + "/approve", null));
        assertEquals(403, status(production, HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", b)));
        // The body is complete, so validation passes and the role check is what refuses the request. (With an
        // incomplete body the request is refused earlier with 400, because Spring validates before method security.)
        assertEquals(403, status(auditor, HttpMethod.POST, "/api/dispatches", Map.of("invoiceId", invoiceAId,
                "dispatchDate", today.toString(), "items", List.of(Map.of("invoiceItemId", invoiceALine,
                        "quantity", new BigDecimal("1"))))));
        assertEquals(403, status(salesmanA, HttpMethod.GET, "/api/reports/sales-register", null));
        assertEquals(403, status(production, HttpMethod.GET, "/api/dashboard", null));
        assertEquals(401, status(null, HttpMethod.GET, "/api/invoices", null));
    }

    // ----- Helpers ---------------------------------------------------------------

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));
        return body(result);
    }

    private long customer(String type, String state, String stateCode) {
        Map<String, Object> body = Map.of("code", code("C"), "name", "Customer " + unique("c"), "customerType", type,
                "billingAddress", "1 Market Road", "state", state, "stateCode", stateCode, "city", "City",
                "creditLimit", 0, "active", true);
        return expect(call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/customers", body), 201).get("id").asLong();
    }

    /** Murukku 200 g at ₹50, 5 % GST. */
    private long murukku() {
        Map<String, Object> body = new HashMap<>(productBody());
        body.put("sellingPrice", 50);
        body.put("gstRate", 5);
        return expect(call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/products", body), 201).get("id").asLong();
    }

    /** A new raw or packaging material in the given unit. */
    private JsonNode material(String type, long unitId) {
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("unitId", unitId);
        String path = "RAW_MATERIAL".equals(type) ? "/api/raw-materials" : "/api/packaging-materials";
        return expect(call(token(RoleCode.ADMIN), HttpMethod.POST, path, body), 201);
    }

    private void adjust(String admin, String type, long itemId, String quantity, String unitCost) {
        Map<String, Object> body = new HashMap<>();
        body.put("itemType", type);
        body.put("itemId", itemId);
        body.put("quantity", new BigDecimal(quantity));
        body.put("reason", "Opening balance for the benchmark");
        if (unitCost != null) {
            body.put("unitCost", new BigDecimal(unitCost));
        }
        expect(call(admin, HttpMethod.POST, "/api/inventory/adjustments", body), 201);
    }

    private static Map<String, Object> line(String type, long itemId, String quantity) {
        return Map.of("itemType", type, "itemId", itemId, "quantity", new BigDecimal(quantity),
                "wastagePercent", BigDecimal.ZERO);
    }

    private static Map<String, Object> order(long customer, long product, String quantity, LocalDate date) {
        return Map.of("customerId", customer, "orderDate", date.toString(),
                "items", List.of(Map.of("productId", product, "quantity", new BigDecimal(quantity))));
    }

    private long createRun(String production, long bom, LocalDate date) {
        return expect(call(production, HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal("1"), "runDate", date.toString(), "supervisorName", "Senthil Kumar")),
                201).get("id").asLong();
    }

    private JsonNode runDetail(String token, long run) {
        return expect(call(token, HttpMethod.GET, "/api/production-runs/" + run, null), 200);
    }

    private JsonNode invoice(String admin, long id) {
        return expect(call(admin, HttpMethod.GET, "/api/invoices/" + id, null), 200);
    }

    private JsonNode order(long id, String token) {
        return expect(call(token, HttpMethod.GET, "/api/sales-orders/" + id, null), 200);
    }

    private String sku(long product) {
        return expect(call(token(RoleCode.ADMIN), HttpMethod.GET, "/api/products/" + product, null), 200)
                .get("sku").asText();
    }

    private String runNoOf(String admin, long run) {
        return runDetail(admin, run).get("runNo").asText();
    }

    private BigDecimal balance(String admin, String type, long itemId) {
        for (JsonNode row : expect(call(admin, HttpMethod.GET, "/api/inventory/balances?itemType=" + type, null), 200)) {
            if (row.get("itemId").asLong() == itemId) {
                return row.get("balanceQuantity").decimalValue();
            }
        }
        throw new AssertionError("no balance for " + type + " " + itemId);
    }

    /**
     * Completion body. quantities maps item id to the actual issue. damaged maps item id to the damaged part of it.
     * Every run line must be present, so the planned quantity is used for any line not in the map.
     */
    private static Map<String, Object> completion(String good, String labour, String gas, List<Map<String, Object>> lines) {
        Map<String, Object> body = new HashMap<>();
        body.put("goodOutput", new BigDecimal(good));
        body.put("labourExpense", new BigDecimal(labour));
        body.put("gasPowerExpense", new BigDecimal(gas));
        body.put("electricityExpense", BigDecimal.ZERO);
        body.put("otherOverheadExpense", BigDecimal.ZERO);
        body.put("lines", lines);
        return body;
    }

    private static List<Map<String, Object>> actuals(JsonNode run, Map<Long, String> issued, Map<Long, String> damaged) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (JsonNode line : run.get("lines")) {
            long itemId = line.get("itemId").asLong();
            BigDecimal issue = issued.containsKey(itemId)
                    ? new BigDecimal(issued.get(itemId)) : line.get("plannedQuantity").decimalValue();
            BigDecimal wasted = damaged.containsKey(itemId) ? new BigDecimal(damaged.get(itemId)) : BigDecimal.ZERO;
            lines.add(Map.of("lineId", line.get("id").asLong(), "actualIssued", issue, "damagedQuantity", wasted));
        }
        return lines;
    }

    private static Map<Long, String> issued(Object... pairs) {
        Map<Long, String> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((Long) pairs[i], (String) pairs[i + 1]);
        }
        return map;
    }

    private static JsonNode lineOf(JsonNode run, long itemId) {
        for (JsonNode line : run.get("lines")) {
            if (line.get("itemId").asLong() == itemId) {
                return line;
            }
        }
        throw new AssertionError("no run line for item " + itemId);
    }

    /** Ledger rows for one item and movement type, posted by the given run. */
    private int ledgerRows(String admin, String type, long itemId, String movement, long run) {
        String runNo = runNoOf(admin, run);
        int count = 0;
        for (JsonNode entry : expect(call(admin, HttpMethod.GET,
                "/api/inventory/ledger?itemType=" + type + "&itemId=" + itemId + "&size=200", null), 200)
                .get("content")) {
            if (movement.equals(entry.get("movementType").asText())
                    && runNo.equals(entry.get("sourceDocumentNo").asText())) {
                count++;
            }
        }
        return count;
    }

    private int dispatchCount(String admin, long invoiceId) {
        return expect(call(admin, HttpMethod.GET, "/api/dispatches?invoiceId=" + invoiceId, null), 200)
                .get("totalElements").asInt();
    }

    private int paymentCount(String admin, long customer) {
        return expect(call(admin, HttpMethod.GET, "/api/payments?customerId=" + customer, null), 200)
                .get("totalElements").asInt();
    }

    private static JsonNode section(JsonNode report, String title) {
        for (JsonNode section : report.get("sections")) {
            if (title.equals(section.get("title").asText())) {
                return section;
            }
        }
        throw new AssertionError("no section " + title);
    }

    /** The total of a labelled column, from the total row of a section. */
    private static BigDecimal total(JsonNode section, String label) {
        JsonNode totals = section.get("totals");
        assertTrue(totals != null && !totals.isNull(), "section has a total row");
        return totals.get(columnIndex(section, label)).decimalValue();
    }

    /** The value of a labelled column in the first row whose first column holds the text. */
    private static BigDecimal rowValue(JsonNode section, String label, String firstColumn) {
        int column = columnIndex(section, label);
        for (JsonNode row : section.get("rows")) {
            if (firstColumn.equals(row.get(0).asText())) {
                return row.get(column).decimalValue();
            }
        }
        throw new AssertionError("no row " + firstColumn);
    }

    private static int columnIndex(JsonNode section, String label) {
        JsonNode columns = section.get("columns");
        for (int i = 0; i < columns.size(); i++) {
            if (label.equals(columns.get(i).get("label").asText())) {
                return i;
            }
        }
        throw new AssertionError("no column " + label);
    }

    private static long sequenceOf(String invoiceNo) {
        return Long.parseLong(invoiceNo.substring(invoiceNo.lastIndexOf('/') + 1));
    }

    private byte[] bytes(String admin, String url) {
        return call(admin, HttpMethod.GET, url, null).getResponse().getContentAsByteArray();
    }

    /** True when some numeric cell in the workbook holds the value. */
    private static boolean hasNumber(byte[] workbook, double value) {
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(workbook))) {
            for (int s = 0; s < book.getNumberOfSheets(); s++) {
                Sheet sheet = book.getSheetAt(s);
                for (Row row : sheet) {
                    for (Cell cell : row) {
                        if (cell.getCellType() == CellType.NUMERIC
                                && Math.abs(cell.getNumericCellValue() - value) < 0.005) {
                            return true;
                        }
                    }
                }
            }
            return false;
        } catch (IOException ex) {
            throw new AssertionError("the Excel export is not a valid workbook", ex);
        }
    }

    private static long sequence(JsonNode invoice) {
        return sequenceOf(invoice.get("invoiceNo").asText());
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)), () -> "expected " + expected + " but was " + actual);
    }

    private static void assertDecimal(String expected, JsonNode actual) {
        assertDecimal(expected, actual.decimalValue());
    }
}
