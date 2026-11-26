package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.ItemType;
import com.nexora.enums.RoleCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Product costing on the NIT Murukku benchmark. Materials: flour opening 100 kg at 42 and 60 kg bought at 45, oil
 * 140/L, spice mix 200/kg, pouch 2.50 each, carton 15 each. The run uses 40 kg flour, 10.5 L oil, 1.2 kg spice, 194
 * pouches (6 damaged) and 9 cartons, with labour 1,200 and gas 600, and gives 188 good packets.
 *
 * <p>The brief gives no selling price for the packet. These tests use ₹40 as an example price, and check the margin
 * against that price.
 */
class ProductionCostingBenchmarkTest extends AbstractApiTest {

    @Autowired
    private JdbcTemplate jdbc;

    /** Items and BOM of one benchmark set. Each call creates new items, so results do not depend on other tests. */
    private record Benchmark(long supplier, long flour, long oil, long spice, long pouch, long carton, long product,
                             long bom) {
    }

    @Test
    void murukkuRunIsCostedAtWeightedAverageRates() {
        Benchmark b = benchmark("40");
        long run = createRun(b.bom());
        completeBenchmarkRun(run, b);

        JsonNode detail = costDetail(run);
        JsonNode summary = detail.get("summary");
        assertTrue(summary.get("costed").asBoolean());
        assertDecimal("188", summary.get("goodPackets"));
        assertDecimal("3435.00", summary.get("rawMaterialCost"));
        assertDecimal("620.00", summary.get("packagingCost"));
        assertDecimal("1800.00", summary.get("overheadCost"));
        assertDecimal("5855.00", summary.get("totalRunCost"));
        assertDecimal("31.1436", summary.get("costPerPacket"));
        assertDecimal("40", summary.get("sellingPrice"));
        assertDecimal("8.8564", summary.get("grossMarginPerPacket"));
        assertDecimal("22.14", summary.get("grossMarginPercent"));
        assertEquals("WEIGHTED_AVERAGE", summary.get("costingMethod").asText());

        assertDecimal("1200", detail.get("labourCost"));
        assertDecimal("600", detail.get("gasCost"));
        assertDecimal("0", detail.get("electricityCost"));
        assertDecimal("0", detail.get("otherOverheadCost"));

        // Flour is valued at (4200 + 2700) / 160 = 43.125, the average after the purchase.
        assertDecimal("43.1250", material(detail, b.flour()).get("unitCost"));
        assertDecimal("1725.00", material(detail, b.flour()).get("materialCost"));
        assertDecimal("140.0000", material(detail, b.oil()).get("unitCost"));
        assertDecimal("1470.00", material(detail, b.oil()).get("materialCost"));
        assertDecimal("200.0000", material(detail, b.spice()).get("unitCost"));
        assertDecimal("240.00", material(detail, b.spice()).get("materialCost"));
        assertDecimal("2.5000", material(detail, b.pouch()).get("unitCost"));
        assertDecimal("485.00", material(detail, b.pouch()).get("materialCost"));
        assertDecimal("6", material(detail, b.pouch()).get("damagedQuantity"));
        assertDecimal("15.0000", material(detail, b.carton()).get("unitCost"));
        assertDecimal("135.00", material(detail, b.carton()).get("materialCost"));
    }

    @Test
    void aLaterPurchaseChangesLaterRunsButNotTheCostOfACompletedRun() {
        Benchmark b = benchmark("40");
        long first = createRun(b.bom());
        completeBenchmarkRun(first, b);

        // The flour price rises. The second run is costed at the new average, 9975 / 180 = 55.41666..., rounded to 55.4167.
        receive(purchase(b.supplier(), ItemType.RAW_MATERIAL, b.flour(), "60", kgUnitId, "80"));
        long second = createRun(b.bom());
        completeBenchmarkRun(second, b);

        JsonNode later = costDetail(second);
        assertDecimal("55.4167", material(later, b.flour()).get("unitCost"));
        assertDecimal("2216.67", material(later, b.flour()).get("materialCost"));
        assertDecimal("6346.67", later.get("summary").get("totalRunCost"));
        assertDecimal("33.7589", later.get("summary").get("costPerPacket"));

        // The first run keeps the cost it was booked with.
        JsonNode earlier = costDetail(first);
        assertDecimal("43.1250", material(earlier, b.flour()).get("unitCost"));
        assertDecimal("5855.00", earlier.get("summary").get("totalRunCost"));
        assertDecimal("31.1436", earlier.get("summary").get("costPerPacket"));
    }

    @Test
    void productProfitabilityAddsUpCostedRunsAtTheirSnapshotPrice() {
        Benchmark b = benchmark("40");
        long first = createRun(b.bom());
        completeBenchmarkRun(first, b);
        receive(purchase(b.supplier(), ItemType.RAW_MATERIAL, b.flour(), "60", kgUnitId, "80"));
        long second = createRun(b.bom());
        completeBenchmarkRun(second, b);

        JsonNode product = productRow(b.product());
        assertEquals(2, product.get("costedRuns").asInt());
        assertDecimal("376", product.get("goodPackets"));
        assertDecimal("12201.67", product.get("totalRunCost"));
        assertDecimal("32.4513", product.get("costPerPacket"));
        // Revenue: 376 packets at ₹40 is 15,040.00. Margin is 15,040 − 12,201.67 = 2,838.33, which is 18.87%.
        assertDecimal("15040.00", product.get("revenue"));
        assertDecimal("2838.33", product.get("estimatedGrossMargin"));
        assertDecimal("18.87", product.get("grossMarginPercent"));

        JsonNode runs = expect(call(admin(), HttpMethod.GET, "/api/costing/runs?productId=" + b.product(), null), 200);
        assertEquals(2, runs.get("totalElements").asInt());
        for (JsonNode row : runs.get("content")) {
            assertTrue(row.get("costed").asBoolean());
        }
    }

    @Test
    void backfillCostsARunFromTheLedgerAndReproducesItsRates() {
        Benchmark b = benchmark("40");
        long run = createRun(b.bom());
        completeBenchmarkRun(run, b);
        // A later purchase must not change what the backfill computes for the run.
        receive(purchase(b.supplier(), ItemType.RAW_MATERIAL, b.flour(), "60", kgUnitId, "80"));

        // Clear the snapshot, as runs completed before the costing migration look.
        jdbc.update("UPDATE production_run_lines SET unit_cost_applied = NULL, material_cost = NULL "
                + "WHERE production_run_id = ?", run);
        jdbc.update("UPDATE production_runs SET costed_at = NULL, costing_method = NULL, raw_material_cost = NULL, "
                + "packaging_cost = NULL, total_run_cost = NULL, cost_per_packet = NULL, "
                + "selling_price_snapshot = NULL WHERE id = ?", run);
        assertFalse(costDetail(run).get("summary").get("costed").asBoolean());
        assertNull(costDetail(run).get("summary").get("totalRunCost").textValue());

        JsonNode result = expect(call(admin(), HttpMethod.POST, "/api/costing/backfill", null), 200);
        assertTrue(result.get("runsCosted").asInt() >= 1);

        JsonNode after = costDetail(run);
        assertEquals("WEIGHTED_AVERAGE_BACKFILLED", after.get("summary").get("costingMethod").asText());
        assertDecimal("43.1250", material(after, b.flour()).get("unitCost"));
        assertDecimal("5855.00", after.get("summary").get("totalRunCost"));
        assertDecimal("31.1436", after.get("summary").get("costPerPacket"));
    }

    @Test
    void rolesThatMayReadCostsAreAdminAuditorAndOwner() {
        Benchmark b = benchmark("40");
        long run = createRun(b.bom());
        completeBenchmarkRun(run, b);

        assertEquals(200, status(token(RoleCode.AUDITOR), HttpMethod.GET, "/api/costing/runs/" + run, null));
        assertEquals(200, status(token(RoleCode.OWNER), HttpMethod.GET, "/api/costing/products", null));
        assertEquals(403, status(token(RoleCode.PRODUCTION), HttpMethod.GET, "/api/costing/runs/" + run, null));
        assertEquals(403, status(token(RoleCode.SALESMAN), HttpMethod.GET, "/api/costing/products", null));
        assertEquals(403, status(token(RoleCode.AUDITOR), HttpMethod.POST, "/api/costing/backfill", null));
    }

    // ----- Benchmark set-up ----------------------------------------------------

    private Benchmark benchmark(String sellingPrice) {
        long supplier = newSupplier();
        long litre = units.findByCode("L").orElseThrow().getId();
        long nos = units.findByCode("NOS").orElseThrow().getId();
        long flour = newRaw(kgUnitId);
        long oil = newRaw(litre);
        long spice = newRaw(kgUnitId);
        long pouch = newPackaging(nos);
        long carton = newPackaging(nos);
        long product = newProduct(sellingPrice);

        // Flour opening stock at a known cost, then the purchase at 45.
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "RAW_MATERIAL",
                "itemId", flour, "quantity", new BigDecimal("100"), "reason", "Opening stock",
                "unitCost", new BigDecimal("42"))), 201);
        receive(purchase(supplier, ItemType.RAW_MATERIAL, flour, "60", kgUnitId, "45"));
        receive(purchase(supplier, ItemType.RAW_MATERIAL, oil, "30", litre, "140"));
        receive(purchase(supplier, ItemType.RAW_MATERIAL, spice, "5", kgUnitId, "200"));
        receive(purchase(supplier, ItemType.PACKAGING_MATERIAL, pouch, "500", nos, "2.5"));
        receive(purchase(supplier, ItemType.PACKAGING_MATERIAL, carton, "30", nos, "15"));

        long bom = bom(product, List.of(
                line("RAW_MATERIAL", flour, "40"),
                line("RAW_MATERIAL", oil, "10"),
                line("RAW_MATERIAL", spice, "1.2"),
                line("PACKAGING_MATERIAL", pouch, "200"),
                line("PACKAGING_MATERIAL", carton, "10")), "200");
        expect(call(admin(), HttpMethod.POST, "/api/boms/" + bom + "/activate", null), 200);
        return new Benchmark(supplier, flour, oil, spice, pouch, carton, product, bom);
    }

    private void completeBenchmarkRun(long run, Benchmark b) {
        Map<Long, String[]> actuals = Map.of(
                b.flour(), new String[]{"40", "0"},
                b.oil(), new String[]{"10.5", "0"},
                b.spice(), new String[]{"1.2", "0"},
                b.pouch(), new String[]{"194", "6"},
                b.carton(), new String[]{"9", "0"});
        List<Map<String, Object>> lines = new ArrayList<>();
        for (JsonNode line : expect(call(admin(), HttpMethod.GET, "/api/production-runs/" + run, null), 200)
                .get("lines")) {
            String[] values = actuals.get(line.get("itemId").asLong());
            lines.add(Map.of("lineId", line.get("id").asLong(),
                    "actualIssued", new BigDecimal(values[0]), "damagedQuantity", new BigDecimal(values[1])));
        }
        Map<String, Object> body = new HashMap<>();
        body.put("goodOutput", new BigDecimal("188"));
        body.put("labourExpense", new BigDecimal("1200"));
        body.put("gasPowerExpense", new BigDecimal("600"));
        body.put("electricityExpense", new BigDecimal("0"));
        body.put("otherOverheadExpense", new BigDecimal("0"));
        body.put("lines", lines);
        expect(call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete", body), 200);
    }

    // ----- Requests ------------------------------------------------------------

    private String admin() {
        return token(RoleCode.ADMIN);
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        return body(result);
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

    private long newProduct(String sellingPrice) {
        Map<String, Object> body = new HashMap<>(productBody());
        body.put("sellingPrice", new BigDecimal(sellingPrice));
        return expect(call(admin(), HttpMethod.POST, "/api/products", body), 201).get("id").asLong();
    }

    private long purchase(long supplier, ItemType type, long itemId, String quantity, long unitId, String price) {
        Map<String, Object> line = Map.of("itemType", type.name(), "itemId", itemId,
                "quantity", new BigDecimal(quantity), "unitId", unitId,
                "unitPrice", new BigDecimal(price), "gstRate", 0);
        return expect(call(admin(), HttpMethod.POST, "/api/purchases", Map.of("supplierId", supplier,
                "supplierInvoiceNo", unique("CST"), "purchaseDate", "2026-11-20", "items", List.of(line))), 201)
                .get("id").asLong();
    }

    private void receive(long purchaseId) {
        expect(call(admin(), HttpMethod.POST, "/api/purchases/" + purchaseId + "/receive", null), 200);
    }

    private static Map<String, Object> line(String type, long itemId, String quantity) {
        return Map.of("itemType", type, "itemId", itemId, "quantity", new BigDecimal(quantity),
                "wastagePercent", BigDecimal.ZERO);
    }

    private long bom(long product, List<Map<String, Object>> lines, String batchOutput) {
        return expect(call(admin(), HttpMethod.POST, "/api/boms", Map.of("productId", product,
                "batchOutputQuantity", new BigDecimal(batchOutput), "items", lines)), 201).get("id").asLong();
    }

    private long createRun(long bom) {
        return expect(call(admin(), HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal("1"), "runDate", "2026-11-25",
                "supervisorName", "Senthil Kumar")), 201).get("id").asLong();
    }

    private JsonNode costDetail(long run) {
        return expect(call(admin(), HttpMethod.GET, "/api/costing/runs/" + run, null), 200);
    }

    private JsonNode productRow(long product) {
        JsonNode rows = expect(call(admin(), HttpMethod.GET, "/api/costing/products", null), 200);
        for (JsonNode row : rows) {
            if (row.get("productId").asLong() == product) {
                return row;
            }
        }
        throw new AssertionError("no profitability row for product " + product);
    }

    private static JsonNode material(JsonNode detail, long itemId) {
        for (JsonNode material : detail.get("materials")) {
            if (material.get("itemId").asLong() == itemId) {
                return material;
            }
        }
        throw new AssertionError("no material " + itemId + " in run cost");
    }

    private static void assertDecimal(String expected, JsonNode actual) {
        assertDecimal(expected, actual.decimalValue());
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)),
                () -> "expected " + expected + " but was " + actual);
    }
}
