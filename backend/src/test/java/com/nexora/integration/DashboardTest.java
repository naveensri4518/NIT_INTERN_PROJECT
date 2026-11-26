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
 * Owner dashboard figures checked against the records and reports they come from. The database is shared between test
 * classes, so the checks compare the dashboard with another read of the same data, and check the changes made here.
 */
class DashboardTest extends AbstractApiTest {

    @Test
    void salesAndOutstandingCardsMatchTheReportsAndTheReceivablesScreen() {
        long order = createApprovedOrder();
        expect(call(admin(), HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201);
        LocalDate today = today();

        JsonNode dashboard = dashboard(today.withDayOfMonth(1).toString(), today.toString());
        JsonNode cards = dashboard.get("cards");

        JsonNode register = expect(call(admin(), HttpMethod.GET,
                "/api/reports/sales-register?from=" + today.withDayOfMonth(1) + "&to=" + today, null), 200);
        JsonNode totals = section(register, "Monthly sales register").get("totals");
        BigDecimal invoiced = column(section(register, "Monthly sales register"), totals, "Invoice total");
        BigDecimal credited = column(section(register, "Monthly sales register"), totals, "Credit note total");
        assertDecimal(invoiced, cards.get("sales").get("invoiced").decimalValue());
        assertDecimal(credited, cards.get("sales").get("credited").decimalValue());
        assertDecimal(invoiced.subtract(credited), cards.get("sales").get("net").decimalValue());

        JsonNode receivables = expect(call(admin(), HttpMethod.GET, "/api/receivables", null), 200);
        assertDecimal(receivables.get("totalOutstanding").decimalValue(),
                cards.get("outstanding").get("total").decimalValue());
    }

    @Test
    void finishedGoodsAndRawStockCardsMatchTheBalanceAndTheStockReport() {
        createApprovedOrder();
        JsonNode dashboard = dashboard(null, null);
        JsonNode cards = dashboard.get("cards");

        BigDecimal units = BigDecimal.ZERO;
        for (JsonNode row : expect(call(admin(), HttpMethod.GET,
                "/api/inventory/balances?itemType=FINISHED_PRODUCT", null), 200)) {
            units = units.add(row.get("balanceQuantity").decimalValue());
        }
        assertDecimal(units, cards.get("finishedGoods").get("units").decimalValue());

        JsonNode stock = expect(call(admin(), HttpMethod.GET,
                "/api/reports/raw-material-stock", null), 200);
        JsonNode section = section(stock, "Raw material stock summary");
        assertDecimal(column(section, section.get("totals"), "Value at closing"),
                cards.get("stockValue").get("raw").decimalValue());
    }

    @Test
    void pendingOrdersCountAndListShowNewSubmissions() {
        JsonNode before = dashboard(null, null).get("alerts").get("pendingOrders");
        createOrderAsSalesman();
        JsonNode after = dashboard(null, null).get("alerts").get("pendingOrders");
        assertEquals(before.get("count").asLong() + 1, after.get("count").asLong());
        assertTrue(after.get("items").size() <= 10, "the alert lists at most ten orders");
    }

    @Test
    void lowStockAlertAppearsForAMaterialBelowItsReorderLevel() {
        long before = dashboard(null, null).get("cards").get("lowStockAlerts").asLong();
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("reorderLevel", new BigDecimal("10"));
        expect(call(admin(), HttpMethod.POST, "/api/raw-materials", body), 201);

        JsonNode dashboard = dashboard(null, null);
        assertEquals(before + 1, dashboard.get("cards").get("lowStockAlerts").asLong());
        assertTrue(dashboard.get("alerts").get("lowStock").get("items").size() > 0);
    }

    @Test
    void yieldVarianceAndExcessConsumptionAlertsShowAFlaggedRun() {
        long bom = bomFor(productId, rawMaterialId, "2", "10");
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "RAW_MATERIAL",
                "itemId", rawMaterialId, "quantity", new BigDecimal("100"), "reason", "Stock for dashboard alert")), 201);
        long before = dashboard(null, null).get("cards").get("varianceAlerts").asLong();

        long run = expect(call(admin(), HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal("1"), "runDate", today().toString(), "supervisorName", "Shift D")), 201)
                .get("id").asLong();
        // Expected 10, good 8: a 20 per cent yield shortfall, well outside the 3 per cent tolerance.
        expect(call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete", Map.of(
                "goodOutput", new BigDecimal("8"), "labourExpense", new BigDecimal("0"),
                "gasPowerExpense", new BigDecimal("0"), "lines", actualsFor(run, "2.5"))), 200);
        String runNo = expect(call(admin(), HttpMethod.GET, "/api/production-runs/" + run, null), 200)
                .get("runNo").asText();

        JsonNode dashboard = dashboard(null, null);
        assertEquals(before + 1, dashboard.get("cards").get("varianceAlerts").asLong());
        assertTrue(hasRun(dashboard.get("alerts").get("yieldVariance").get("items"), runNo),
                "the flagged run is listed under yield variance");
        assertTrue(hasRun(dashboard.get("alerts").get("excessConsumption").get("items"), runNo),
                "the run's excess raw material is listed under consumption");
    }

    @Test
    void chartsCoverTwelveMonthsAndTheDateFilterNarrowsThePeriodCards() {
        JsonNode dashboard = dashboard("2000-01-01", "2000-01-31");
        assertEquals(12, dashboard.get("charts").get("monthlySales").size());
        assertEquals(12, dashboard.get("charts").get("revenueVsCost").size());
        assertEquals(0, dashboard.get("cards").get("sales").get("invoiced").decimalValue().signum());
        assertEquals(LocalDate.of(2000, 1, 1).toString(), dashboard.get("from").asText());
    }

    @Test
    void auditorsCanReadTheDashboardAndOthersCannot() {
        assertEquals(200, status(token(RoleCode.OWNER), HttpMethod.GET, "/api/dashboard", null));
        assertEquals(200, status(token(RoleCode.AUDITOR), HttpMethod.GET, "/api/dashboard", null));
        assertEquals(403, status(token(RoleCode.PRODUCTION), HttpMethod.GET, "/api/dashboard", null));
        assertEquals(403, status(token(RoleCode.SALESMAN), HttpMethod.GET, "/api/dashboard", null));
    }

    // ----- Helpers -------------------------------------------------------------

    private String admin() {
        return token(RoleCode.ADMIN);
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private JsonNode dashboard(String from, String to) {
        StringBuilder url = new StringBuilder("/api/dashboard?");
        if (from != null) {
            url.append("from=").append(from).append('&');
        }
        if (to != null) {
            url.append("to=").append(to);
        }
        return expect(call(admin(), HttpMethod.GET, url.toString(), null), 200);
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        return body(result);
    }

    private static JsonNode section(JsonNode report, String title) {
        for (JsonNode section : report.get("sections")) {
            if (title.equals(section.get("title").asText())) {
                return section;
            }
        }
        throw new AssertionError("no section " + title);
    }

    /** The total of a labelled column, from a report section's total row. */
    private static BigDecimal column(JsonNode section, JsonNode totals, String label) {
        JsonNode columns = section.get("columns");
        for (int i = 0; i < columns.size(); i++) {
            if (label.equals(columns.get(i).get("label").asText())) {
                JsonNode value = totals.get(i);
                return value == null || value.isNull() ? BigDecimal.ZERO : value.decimalValue();
            }
        }
        throw new AssertionError("no column " + label);
    }

    private static boolean hasRun(JsonNode items, String runNo) {
        for (JsonNode item : items) {
            if (runNo.equals(item.get("runNo").asText())) {
                return true;
            }
        }
        return false;
    }

    private static void assertDecimal(BigDecimal expected, BigDecimal actual) {
        assertEquals(0, expected.compareTo(actual), () -> "expected " + expected + " but was " + actual);
    }

    private long bomFor(long product, long rawMaterial, String quantity, String batchOutput) {
        long packaging = newPackaging();
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "PACKAGING_MATERIAL",
                "itemId", packaging, "quantity", new BigDecimal("100"), "reason", "Packaging for dashboard test")), 201);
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
}
