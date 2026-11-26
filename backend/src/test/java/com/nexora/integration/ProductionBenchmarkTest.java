package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.ItemType;
import com.nexora.enums.RoleCode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;

/**
 * NIT benchmark: Murukku 200 g, one batch. Expected output 200 packets, actual good output 188.
 * The expected numbers come from the benchmark brief. Each test creates its own items, so results do not depend on
 * the seed data or on other tests. Lines are matched by item id, because item codes are generated per run.
 */
class ProductionBenchmarkTest extends AbstractApiTest {

    /** Items and BOM of the Murukku benchmark. */
    private record Benchmark(long flour, long oil, long spice, long pouch, long carton, long product, long bom) {
    }

    @Test
    void murukkuBenchmarkPostsTheExpectedStockAndVariances() {
        Benchmark b = benchmark();

        JsonNode preview = expect(call(admin(), HttpMethod.GET,
                "/api/production-runs/preview?bomId=" + b.bom() + "&batchCount=1", null), 200);
        assertTrue(preview.get("sufficient").asBoolean());
        assertDecimal("200", preview.get("expectedOutput").decimalValue());

        long run = createRun(b.bom(), "1");
        JsonNode planned = detail(run);
        assertDecimal("200", planned.get("expectedOutput").decimalValue());
        assertDecimal("40", line(planned, b.flour()).get("plannedQuantity").decimalValue());
        assertDecimal("10", line(planned, b.oil()).get("plannedQuantity").decimalValue());
        assertDecimal("1.2", line(planned, b.spice()).get("plannedQuantity").decimalValue());
        assertDecimal("200", line(planned, b.pouch()).get("plannedQuantity").decimalValue());
        assertDecimal("10", line(planned, b.carton()).get("plannedQuantity").decimalValue());

        // Actuals: oil 10.5 L, 194 pouches issued of which 6 damaged, 9 cartons, 188 good packets.
        Map<Long, String[]> actuals = Map.of(
                b.flour(), new String[]{"40", "0"},
                b.oil(), new String[]{"10.5", "0"},
                b.spice(), new String[]{"1.2", "0"},
                b.pouch(), new String[]{"194", "6"},
                b.carton(), new String[]{"9", "0"});
        JsonNode completed = completeRun(run, "188", "900", "350", actuals);
        assertEquals("COMPLETED", completed.get("status").asText());

        // Stock after posting.
        assertDecimal("120", balance(ItemType.RAW_MATERIAL, b.flour()));
        assertDecimal("19.5", balance(ItemType.RAW_MATERIAL, b.oil()));
        assertDecimal("8.8", balance(ItemType.RAW_MATERIAL, b.spice()));
        assertDecimal("306", balance(ItemType.PACKAGING_MATERIAL, b.pouch()));
        assertDecimal("21", balance(ItemType.PACKAGING_MATERIAL, b.carton()));
        assertDecimal("238", balance(ItemType.FINISHED_PRODUCT, b.product()));

        // Pouches: 188 used for good output and 6 damaged, a total reduction of 194.
        List<JsonNode> pouchRows = ledger(ItemType.PACKAGING_MATERIAL, b.pouch());
        assertDecimal("188", find(pouchRows, "PRODUCTION_ISSUE").get("quantityOut").decimalValue());
        assertDecimal("6", find(pouchRows, "PRODUCTION_WASTAGE").get("quantityOut").decimalValue());
        assertDecimal("188", find(ledger(ItemType.FINISHED_PRODUCT, b.product()), "PRODUCTION_OUTPUT")
                .get("quantityIn").decimalValue());

        // Variances.
        assertDecimal("-6", completed.get("yieldVariancePct").decimalValue());
        assertTrue(completed.get("yieldAlert").asBoolean());
        assertTrue(completed.get("flagged").asBoolean());
        assertDecimal("0", line(completed, b.flour()).get("consumptionVariancePct").decimalValue());
        assertFalse(line(completed, b.flour()).get("consumptionAlert").asBoolean());
        assertDecimal("5", line(completed, b.oil()).get("consumptionVariancePct").decimalValue());
        assertTrue(line(completed, b.oil()).get("consumptionAlert").asBoolean());
        assertDecimal("0", line(completed, b.spice()).get("consumptionVariancePct").decimalValue());
        assertDecimal("-3", line(completed, b.pouch()).get("consumptionVariancePct").decimalValue());
        assertFalse(line(completed, b.pouch()).get("consumptionAlert").asBoolean());
        assertDecimal("-10", line(completed, b.carton()).get("consumptionVariancePct").decimalValue());
        assertTrue(line(completed, b.carton()).get("consumptionAlert").asBoolean());

        // Expenses per good packet: (900 + 350) / 188.
        assertDecimal("6.6489", completed.get("costPerGoodUnit").decimalValue());

        // Report and history.
        JsonNode report = expect(call(admin(), HttpMethod.GET,
                "/api/production-runs/report?productId=" + b.product(), null), 200);
        assertEquals(1, report.get("products").size());
        JsonNode product = report.get("products").get(0);
        assertDecimal("-6", product.get("yieldVariancePct").decimalValue());
        assertDecimal("188", product.get("goodOutput").decimalValue());
        assertDecimal("200", material(product, b.pouch()).get("plannedTotal").decimalValue());
        assertDecimal("194", material(product, b.pouch()).get("actualIssuedTotal").decimalValue());
        assertDecimal("6", material(product, b.pouch()).get("damagedTotal").decimalValue());
        assertEquals(1, report.get("flaggedRunCount").asInt());

        JsonNode flagged = expect(call(admin(), HttpMethod.GET,
                "/api/production-runs?flaggedOnly=true&productId=" + b.product(), null), 200);
        assertEquals(1, flagged.get("totalElements").asInt());
    }

    @Test
    void completingARunASecondTimePostsNothing() {
        Benchmark b = benchmark();
        long run = createRun(b.bom(), "1");
        expect(call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completeBody("188", "0", "0", planned(run))), 200);

        assertEquals(422, status(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completeBody("188", "0", "0", planned(run))));

        // The first posting used the planned 200 pouches, so 300 remain. The second posting changed nothing.
        assertDecimal("238", balance(ItemType.FINISHED_PRODUCT, b.product()));
        assertDecimal("300", balance(ItemType.PACKAGING_MATERIAL, b.pouch()));
    }

    @Test
    void shortMaterialRollsBackTheWholePostingAndLeavesTheRunOpen() {
        long supplier = newSupplier();
        long flour = newRaw(kgUnitId);
        long pouch = newPackaging(nosId());
        long product = newProduct();
        receive(purchase(supplier, ItemType.RAW_MATERIAL, flour, "5", kgUnitId, "50"));
        receive(purchase(supplier, ItemType.PACKAGING_MATERIAL, pouch, "1000", nosId(), "1"));
        long bom = bom(product, List.of(line("RAW_MATERIAL", flour, "1.5", "0"),
                line("PACKAGING_MATERIAL", pouch, "1", "0")), "10");
        expect(call(admin(), HttpMethod.POST, "/api/boms/" + bom + "/activate", null), 200);

        // Planning shows the shortage. Planning itself is allowed.
        JsonNode preview = expect(call(admin(), HttpMethod.GET,
                "/api/production-runs/preview?bomId=" + bom + "&batchCount=100", null), 200);
        assertFalse(preview.get("sufficient").asBoolean());
        assertDecimal("145", previewLine(preview, flour).get("shortageQuantity").decimalValue());

        long run = createRun(bom, "100");
        MvcResult result = call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completeBody("100", "0", "0", planned(run)));
        assertEquals(422, result.getResponse().getStatus());
        assertTrue(body(result).get("detail").asText().contains("Insufficient stock"));

        assertDecimal("5", balance(ItemType.RAW_MATERIAL, flour));
        assertDecimal("1000", balance(ItemType.PACKAGING_MATERIAL, pouch));
        assertDecimal("0", balance(ItemType.FINISHED_PRODUCT, product));
        assertEquals("PLANNED", detail(run).get("status").asText());
    }

    @Test
    void runKeepsTheBomVersionItWasPlannedWith() {
        long supplier = newSupplier();
        long raw = newRaw(kgUnitId);
        long pouch = newPackaging(nosId());
        long product = newProduct();
        receive(purchase(supplier, ItemType.RAW_MATERIAL, raw, "500", kgUnitId, "50"));
        receive(purchase(supplier, ItemType.PACKAGING_MATERIAL, pouch, "500", nosId(), "1"));
        long v1 = bom(product, List.of(line("RAW_MATERIAL", raw, "1", "0"),
                line("PACKAGING_MATERIAL", pouch, "1", "0")), "10");
        expect(call(admin(), HttpMethod.POST, "/api/boms/" + v1 + "/activate", null), 200);
        long run = createRun(v1, "1");

        long v2 = bom(product, List.of(line("RAW_MATERIAL", raw, "2", "0"),
                line("PACKAGING_MATERIAL", pouch, "1", "0")), "10");
        expect(call(admin(), HttpMethod.POST, "/api/boms/" + v2 + "/activate", null), 200);

        JsonNode historical = detail(run);
        assertEquals(1, historical.get("bomVersion").asInt());
        assertDecimal("1", line(historical, raw).get("plannedQuantity").decimalValue());

        JsonNode current = detail(createRun(v2, "1"));
        assertEquals(2, current.get("bomVersion").asInt());
        assertDecimal("2", line(current, raw).get("plannedQuantity").decimalValue());

        // The superseded version can no longer be planned.
        assertEquals(422, status(admin(), HttpMethod.GET,
                "/api/production-runs/preview?bomId=" + v1 + "&batchCount=1", null));
    }

    @Test
    void toleranceChangesApplyOnlyToRunsPlannedAfterTheChange() {
        Benchmark b = benchmark();
        long before = createRun(b.bom(), "1");
        try {
            expect(call(admin(), HttpMethod.PUT, "/api/production-settings",
                    Map.of("consumptionTolerancePct", 10, "yieldTolerancePct", 10)), 200);
            long after = createRun(b.bom(), "1");
            assertDecimal("3", detail(before).get("consumptionTolerancePct").decimalValue());
            assertDecimal("10", detail(after).get("consumptionTolerancePct").decimalValue());
        } finally {
            expect(call(admin(), HttpMethod.PUT, "/api/production-settings",
                    Map.of("consumptionTolerancePct", 3, "yieldTolerancePct", 3)), 200);
        }
    }

    @Test
    void completionRejectsDamageLargerThanIssueAndMissingLines() {
        Benchmark b = benchmark();
        long run = createRun(b.bom(), "1");

        List<Map<String, Object>> damagedTooMuch = new ArrayList<>();
        for (JsonNode runLine : detail(run).get("lines")) {
            boolean pouch = runLine.get("itemId").asLong() == b.pouch();
            damagedTooMuch.add(Map.of("lineId", runLine.get("id").asLong(),
                    "actualIssued", new BigDecimal(pouch ? "194" : runLine.get("plannedQuantity").asText()),
                    "damagedQuantity", new BigDecimal(pouch ? "195" : "0")));
        }
        assertEquals(422, status(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completeBody("188", "0", "0", damagedTooMuch)));

        assertEquals(400, status(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completeBody("188", "0", "0", planned(run).subList(0, 4))));
        assertEquals("PLANNED", detail(run).get("status").asText());
    }

    @Test
    void auditorAndSalesmanCannotPostOrPreview() {
        Benchmark b = benchmark();
        long run = createRun(b.bom(), "1");
        assertEquals(403, status(token(RoleCode.AUDITOR), HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completeBody("188", "0", "0", planned(run))));
        assertEquals(403, status(token(RoleCode.SALESMAN), HttpMethod.GET,
                "/api/production-runs/preview?bomId=" + b.bom() + "&batchCount=1", null));
    }

    // ----- Benchmark set-up ----------------------------------------------------

    /** Suppliers, materials with opening stock, finished goods and the BOM, as stated in the benchmark brief. */
    private Benchmark benchmark() {
        long supplier = newSupplier();
        long litre = units.findByCode("L").orElseThrow().getId();
        long flour = newRaw(kgUnitId);
        long oil = newRaw(litre);
        long spice = newRaw(kgUnitId);
        long pouch = newPackaging(nosId());
        long carton = newPackaging(nosId());
        long product = newProduct();
        receive(purchase(supplier, ItemType.RAW_MATERIAL, flour, "160", kgUnitId, "60"));
        receive(purchase(supplier, ItemType.RAW_MATERIAL, oil, "30", litre, "180"));
        receive(purchase(supplier, ItemType.RAW_MATERIAL, spice, "10", kgUnitId, "400"));
        receive(purchase(supplier, ItemType.PACKAGING_MATERIAL, pouch, "500", nosId(), "3"));
        receive(purchase(supplier, ItemType.PACKAGING_MATERIAL, carton, "30", nosId(), "28"));
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", product, "quantity", 50, "reason", "Opening finished goods")), 201);
        long bom = bom(product, List.of(
                line("RAW_MATERIAL", flour, "40", "0"),
                line("RAW_MATERIAL", oil, "10", "0"),
                line("RAW_MATERIAL", spice, "1.2", "0"),
                line("PACKAGING_MATERIAL", pouch, "200", "0"),
                line("PACKAGING_MATERIAL", carton, "10", "0")), "200");
        expect(call(admin(), HttpMethod.POST, "/api/boms/" + bom + "/activate", null), 200);
        return new Benchmark(flour, oil, spice, pouch, carton, product, bom);
    }

    // ----- Requests ------------------------------------------------------------

    private String admin() {
        return token(RoleCode.ADMIN);
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));
        return body(result);
    }

    private long nosId() {
        return units.findByCode("NOS").orElseThrow().getId();
    }

    private long newSupplier() {
        return expect(call(admin(), HttpMethod.POST, "/api/suppliers", supplierBody()), 201).get("id").asLong();
    }

    private long newRaw(long unitId) {
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("unitId", unitId);
        return expect(call(admin(), HttpMethod.POST, "/api/raw-materials", body), 201).get("id").asLong();
    }

    private long newPackaging(long unitId) {
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("unitId", unitId);
        return expect(call(admin(), HttpMethod.POST, "/api/packaging-materials", body), 201).get("id").asLong();
    }

    private long newProduct() {
        return expect(call(admin(), HttpMethod.POST, "/api/products", productBody()), 201).get("id").asLong();
    }

    private long purchase(long supplier, ItemType type, long itemId, String quantity, long unitId, String price) {
        Map<String, Object> line = Map.of("itemType", type.name(), "itemId", itemId,
                "quantity", new BigDecimal(quantity), "unitId", unitId,
                "unitPrice", new BigDecimal(price), "gstRate", 0);
        return expect(call(admin(), HttpMethod.POST, "/api/purchases", Map.of("supplierId", supplier,
                "supplierInvoiceNo", unique("BM"), "purchaseDate", "2026-11-20", "items", List.of(line))), 201)
                .get("id").asLong();
    }

    private void receive(long purchaseId) {
        expect(call(admin(), HttpMethod.POST, "/api/purchases/" + purchaseId + "/receive", null), 200);
    }

    private static Map<String, Object> line(String type, long itemId, String quantity, String wastage) {
        return Map.of("itemType", type, "itemId", itemId, "quantity", new BigDecimal(quantity),
                "wastagePercent", new BigDecimal(wastage));
    }

    private long bom(long product, List<Map<String, Object>> lines, String batchOutput) {
        return expect(call(admin(), HttpMethod.POST, "/api/boms", Map.of("productId", product,
                "batchOutputQuantity", new BigDecimal(batchOutput), "items", lines)), 201).get("id").asLong();
    }

    private long createRun(long bom, String batches) {
        return expect(call(admin(), HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal(batches), "runDate", "2026-11-25",
                "supervisorName", "Senthil Kumar")), 201).get("id").asLong();
    }

    private JsonNode detail(long run) {
        return expect(call(admin(), HttpMethod.GET, "/api/production-runs/" + run, null), 200);
    }

    /** Posts actual issue and damage per item id. */
    private JsonNode completeRun(long run, String good, String labour, String gas, Map<Long, String[]> actuals) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (JsonNode line : detail(run).get("lines")) {
            String[] values = actuals.get(line.get("itemId").asLong());
            lines.add(Map.of("lineId", line.get("id").asLong(),
                    "actualIssued", new BigDecimal(values[0]), "damagedQuantity", new BigDecimal(values[1])));
        }
        return expect(call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete",
                completeBody(good, labour, gas, lines)), 200);
    }

    /** Actuals equal to the planned quantities, with no damage. */
    private List<Map<String, Object>> planned(long run) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (JsonNode line : detail(run).get("lines")) {
            lines.add(Map.of("lineId", line.get("id").asLong(),
                    "actualIssued", new BigDecimal(line.get("plannedQuantity").asText()),
                    "damagedQuantity", BigDecimal.ZERO));
        }
        return lines;
    }

    private static Map<String, Object> completeBody(String good, String labour, String gas,
                                                    List<Map<String, Object>> lines) {
        Map<String, Object> body = new HashMap<>();
        body.put("goodOutput", new BigDecimal(good));
        body.put("labourExpense", new BigDecimal(labour));
        body.put("gasPowerExpense", new BigDecimal(gas));
        body.put("lines", lines);
        return body;
    }

    // ----- Response lookups ----------------------------------------------------

    private static JsonNode line(JsonNode run, long itemId) {
        for (JsonNode line : run.get("lines")) {
            if (line.get("itemId").asLong() == itemId) {
                return line;
            }
        }
        throw new AssertionError("no run line for item " + itemId);
    }

    private static JsonNode previewLine(JsonNode preview, long itemId) {
        for (JsonNode line : preview.get("lines")) {
            if (line.get("itemId").asLong() == itemId) {
                return line;
            }
        }
        throw new AssertionError("no preview line for item " + itemId);
    }

    private static JsonNode material(JsonNode product, long itemId) {
        for (JsonNode material : product.get("materials")) {
            if (material.get("itemId").asLong() == itemId) {
                return material;
            }
        }
        throw new AssertionError("no material " + itemId + " in report");
    }

    private BigDecimal balance(ItemType type, long itemId) {
        JsonNode rows = expect(call(admin(), HttpMethod.GET, "/api/inventory/balances?itemType=" + type, null), 200);
        for (JsonNode row : rows) {
            if (row.get("itemId").asLong() == itemId) {
                return row.get("balanceQuantity").decimalValue();
            }
        }
        throw new AssertionError("no balance for " + type + " " + itemId);
    }

    private List<JsonNode> ledger(ItemType type, long itemId) {
        JsonNode page = expect(call(admin(), HttpMethod.GET,
                "/api/inventory/ledger?itemType=" + type + "&itemId=" + itemId + "&size=200", null), 200);
        List<JsonNode> rows = new ArrayList<>();
        page.get("content").forEach(rows::add);
        return rows;
    }

    private static JsonNode find(List<JsonNode> rows, String movementType) {
        for (JsonNode row : rows) {
            if (row.get("movementType").asText().equals(movementType)) {
                return row;
            }
        }
        throw new AssertionError("no " + movementType + " row");
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)), () -> "expected " + expected + " but was " + actual);
    }
}
