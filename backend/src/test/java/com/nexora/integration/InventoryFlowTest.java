package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
 * End-to-end stock checks through the HTTP API. Every test creates its own items, so balances start at zero
 * and the expected numbers do not depend on other tests or earlier runs.
 */
class InventoryFlowTest extends AbstractApiTest {

    /** Invoice created for each approved order in these tests, so dispatch can be recorded against it. */
    private final Map<Long, Long> invoiceByOrder = new java.util.HashMap<>();

    // ----- Purchase receipts -------------------------------------------------

    @Test
    void receiptsAddStockInTheStockUnitAndLedgerShowsRunningBalance() {
        long supplier = newSupplier();
        long raw = newRaw(kgUnitId, 0);

        receive(purchase(supplier, ItemType.RAW_MATERIAL, raw, "10", kgUnitId, "50"));
        receive(purchase(supplier, ItemType.RAW_MATERIAL, raw, "2500", units.findByCode("G").orElseThrow().getId(), "0.05"));

        assertDecimal("12.5", balance(ItemType.RAW_MATERIAL, raw));
        List<JsonNode> rows = ledger(ItemType.RAW_MATERIAL, raw);
        assertEquals(2, rows.size());
        assertEquals("PURCHASE_RECEIPT", rows.get(0).get("movementType").asText());
        assertDecimal("10", rows.get(0).get("quantityIn").decimalValue());
        assertDecimal("10", rows.get(0).get("runningBalance").decimalValue());
        assertDecimal("2.5", rows.get(1).get("quantityIn").decimalValue());
        assertDecimal("12.5", rows.get(1).get("runningBalance").decimalValue());
        assertEquals(accounts.get(RoleCode.ADMIN), rows.get(1).get("recordedBy").asText());
    }

    @Test
    void purchaseWithAUnitThatHasNoRuleIsRejectedBeforeItIsReceived() {
        long supplier = newSupplier();
        long raw = newRaw(kgUnitId, 0);
        MvcResult result = call(admin(), HttpMethod.POST, "/api/purchases",
                purchaseBody(supplier, ItemType.RAW_MATERIAL, raw, "1", pieceUnitId, "10"));
        assertEquals(422, result.getResponse().getStatus());
    }

    @Test
    void receivedPurchaseCannotBeReceivedTwice() {
        long supplier = newSupplier();
        long raw = newRaw(kgUnitId, 0);
        long purchase = purchase(supplier, ItemType.RAW_MATERIAL, raw, "4", kgUnitId, "10");
        receive(purchase);
        assertEquals(422, status(admin(), HttpMethod.POST, "/api/purchases/" + purchase + "/receive", null));
        assertDecimal("4", balance(ItemType.RAW_MATERIAL, raw));
    }

    @Test
    void itemRuleConvertsCartonsIntoStockPieces() {
        long supplier = newSupplier();
        long raw = newRaw(units.findByCode("PCS").orElseThrow().getId(), 0);
        long carton = units.findByCode("CTN").orElseThrow().getId();
        Map<String, Object> rule = Map.of("itemType", "RAW_MATERIAL", "itemId", raw, "fromUnitId", carton,
                "toUnitId", units.findByCode("PCS").orElseThrow().getId(), "factor", 24);
        assertEquals(201, status(admin(), HttpMethod.POST, "/api/inventory/unit-conversions", rule));
        assertEquals(409, status(admin(), HttpMethod.POST, "/api/inventory/unit-conversions", rule));

        receive(purchase(supplier, ItemType.RAW_MATERIAL, raw, "2", carton, "240"));
        assertDecimal("48", balance(ItemType.RAW_MATERIAL, raw));
    }

    // ----- Production --------------------------------------------------------

    // Production runs are covered by ProductionBenchmarkTest.

    // ----- Dispatch and sales returns -----------------------------------------

    @Test
    void dispatchReducesStockAndMovesTheOrderThroughItsStates() {
        long product = newProduct();
        adjust(ItemType.FINISHED_PRODUCT, product, "25");
        long order = approvedOrder(product, "10");

        long line = remainingLine(order, product);
        expect(call(admin(), HttpMethod.POST, "/api/dispatches", dispatchBody(order, line, "4")), 201);
        assertDecimal("21", balance(ItemType.FINISHED_PRODUCT, product));
        assertEquals("PARTIALLY_DISPATCHED", orderStatus(order));

        assertTrue(openOrderIds(token(RoleCode.PRODUCTION)).contains(order));

        expect(call(admin(), HttpMethod.POST, "/api/dispatches", dispatchBody(order, line, "6")), 201);
        assertDecimal("15", balance(ItemType.FINISHED_PRODUCT, product));
        assertEquals("DISPATCHED", orderStatus(order));
        assertFalse(openOrderIds(admin()).contains(order));

        assertEquals(422, status(admin(), HttpMethod.POST, "/api/dispatches", dispatchBody(order, line, "1")));
    }

    private java.util.Set<Long> openOrderIds(String token) {
        return openOrderIdsFromInvoices();
    }

    @Test
    void dispatchBeyondTheOpenOrderQuantityIsRejected() {
        long product = newProduct();
        adjust(ItemType.FINISHED_PRODUCT, product, "25");
        long order = approvedOrder(product, "3");
        long line = remainingLine(order, product);
        assertEquals(422, status(admin(), HttpMethod.POST, "/api/dispatches", dispatchBody(order, line, "4")));
        assertDecimal("25", balance(ItemType.FINISHED_PRODUCT, product));
    }

    @Test
    void approvalRefusesAnOrderBeyondAvailableStock() {
        long product = newProduct();
        adjust(ItemType.FINISHED_PRODUCT, product, "5");
        Map<String, Object> body = Map.of("customerId", customerId, "orderDate", "2026-11-22",
                "items", List.of(Map.of("productId", product, "quantity", new BigDecimal("8"))));
        long order = expect(call(admin(), HttpMethod.POST, "/api/sales-orders", body), 201).get("id").asLong();

        MvcResult result = call(admin(), HttpMethod.POST, "/api/sales-orders/" + order + "/approve", null);
        assertEquals(422, result.getResponse().getStatus());
        assertTrue(body(result).get("detail").asText().contains("shortage 3"));
        assertEquals("SUBMITTED", orderStatus(order));
        assertDecimal("5", balance(ItemType.FINISHED_PRODUCT, product));
    }

    @Test
    void salesReturnAddsFinishedGoodsBackToStock() {
        long product = newProduct();
        expect(call(admin(), HttpMethod.POST, "/api/inventory/sales-returns",
                Map.of("productId", product, "quantity", 3, "reason", "Damaged packet returned")), 201);
        assertDecimal("3", balance(ItemType.FINISHED_PRODUCT, product));
        assertEquals("SALES_RETURN", ledger(ItemType.FINISHED_PRODUCT, product).get(0).get("movementType").asText());
    }

    // ----- Reconciliation, ledger and alerts ----------------------------------

    @Test
    void reconciliationPostsOnlyTheDifferenceAndSecondCountIsClean() {
        long supplier = newSupplier();
        long raw = newRaw(kgUnitId, 0);
        receive(purchase(supplier, ItemType.RAW_MATERIAL, raw, "20", kgUnitId, "50"));

        JsonNode first = expect(call(admin(), HttpMethod.POST, "/api/inventory/reconciliations",
                countBody(raw, "18")), 201);
        assertEquals(1, first.get("adjustedCount").asInt());
        assertNotNull(first.get("documentNo").asText());
        assertDecimal("-2", first.get("lines").get(0).get("differenceQuantity").decimalValue());
        assertDecimal("18", balance(ItemType.RAW_MATERIAL, raw));

        JsonNode second = expect(call(admin(), HttpMethod.POST, "/api/inventory/reconciliations",
                countBody(raw, "18")), 201);
        assertEquals(0, second.get("adjustedCount").asInt());
        assertNull(second.get("documentNo").textValue());
        assertDecimal("18", balance(ItemType.RAW_MATERIAL, raw));

        List<JsonNode> rows = ledger(ItemType.RAW_MATERIAL, raw);
        assertEquals(2, rows.size());
        assertEquals("STOCK_ADJUSTMENT", rows.get(1).get("movementType").asText());
        assertDecimal("18", rows.get(1).get("runningBalance").decimalValue());
    }

    @Test
    void lowStockAlertsWhenBalanceReachesTheReorderLevelOnly() {
        long supplier = newSupplier();
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("reorderLevel", 50);
        long raw = expect(call(admin(), HttpMethod.POST, "/api/raw-materials", body), 201).get("id").asLong();
        receive(purchase(supplier, ItemType.RAW_MATERIAL, raw, "10", kgUnitId, "50"));

        JsonNode balance = balanceRow(ItemType.RAW_MATERIAL, raw);
        assertTrue(balance.get("lowStock").asBoolean());
        assertDecimal("50", balance.get("reorderLevel").decimalValue());

        JsonNode summary = expect(call(admin(), HttpMethod.GET, "/api/inventory/summary", null), 200);
        boolean listed = false;
        for (JsonNode item : summary.get("lowStockItems")) {
            listed |= item.get("itemId").asLong() == raw && item.get("itemType").asText().equals("RAW_MATERIAL");
        }
        assertTrue(listed);

        long product = newProduct();
        assertFalse(balanceRow(ItemType.FINISHED_PRODUCT, product).get("lowStock").asBoolean());
        assertTrue(balanceRow(ItemType.FINISHED_PRODUCT, product).get("reorderLevel").isNull());
    }

    // ----- Permissions -------------------------------------------------------

    @Test
    void permissionsFollowTheRoleMatrix() {
        long supplier = newSupplier();
        long raw = newRaw(kgUnitId, 0);
        String auditor = token(RoleCode.AUDITOR);
        String salesman = token(RoleCode.SALESMAN);
        String production = token(RoleCode.PRODUCTION);

        assertEquals(403, status(auditor, HttpMethod.POST, "/api/purchases",
                purchaseBody(supplier, ItemType.RAW_MATERIAL, raw, "1", kgUnitId, "10")));
        assertEquals(403, status(salesman, HttpMethod.POST, "/api/dispatches",
                dispatchBody(1L, 1L, "1")));
        assertEquals(403, status(auditor, HttpMethod.POST, "/api/production-runs",
                Map.of("bomId", 1, "batchCount", 1, "runDate", "2026-11-21")));
        assertEquals(201, status(production, HttpMethod.POST, "/api/inventory/adjustments",
                Map.of("itemType", "RAW_MATERIAL", "itemId", raw, "quantity", 1, "reason", "Permission check")));
        assertEquals(200, status(auditor, HttpMethod.GET, "/api/inventory/ledger?itemType=RAW_MATERIAL&itemId=" + raw, null));
    }

    // ----- Helpers -----------------------------------------------------------

    private String admin() {
        return token(RoleCode.ADMIN);
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));
        return body(result);
    }

    private long newSupplier() {
        return expect(call(admin(), HttpMethod.POST, "/api/suppliers", supplierBody()), 201).get("id").asLong();
    }

    private long newRaw(long unitId, int reorderLevel) {
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("unitId", unitId);
        body.put("reorderLevel", reorderLevel);
        return expect(call(admin(), HttpMethod.POST, "/api/raw-materials", body), 201).get("id").asLong();
    }

    private long newProduct() {
        return expect(call(admin(), HttpMethod.POST, "/api/products", productBody()), 201).get("id").asLong();
    }

    private long purchase(long supplier, ItemType type, long itemId, String quantity, long unitId, String price) {
        return expect(call(admin(), HttpMethod.POST, "/api/purchases",
                purchaseBody(supplier, type, itemId, quantity, unitId, price)), 201).get("id").asLong();
    }

    private void receive(long purchaseId) {
        expect(call(admin(), HttpMethod.POST, "/api/purchases/" + purchaseId + "/receive", null), 200);
    }

    private Map<String, Object> purchaseBody(long supplier, ItemType type, long itemId, String quantity, long unitId,
                                             String price) {
        Map<String, Object> line = Map.of("itemType", type.name(), "itemId", itemId,
                "quantity", new BigDecimal(quantity), "unitId", unitId,
                "unitPrice", new BigDecimal(price), "gstRate", 0);
        return Map.of("supplierId", supplier, "supplierInvoiceNo", unique("INV"),
                "purchaseDate", "2026-11-20", "items", List.of(line));
    }

    private void adjust(ItemType type, long itemId, String quantity) {
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments",
                Map.of("itemType", type.name(), "itemId", itemId, "quantity", new BigDecimal(quantity),
                        "reason", "Opening count for test")), 201);
    }

    private long approvedOrder(long product, String quantity) {
        Map<String, Object> body = Map.of("customerId", customerId, "orderDate", "2026-11-22",
                "items", List.of(Map.of("productId", product, "quantity", new BigDecimal(quantity))));
        long order = expect(call(admin(), HttpMethod.POST, "/api/sales-orders", body), 201).get("id").asLong();
        expect(call(admin(), HttpMethod.POST, "/api/sales-orders/" + order + "/approve", null), 200);
        // Dispatch is recorded against an invoice, so the approved order is invoiced here.
        long invoice = expect(call(admin(), HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201)
                .get("id").asLong();
        invoiceByOrder.put(order, invoice);
        return order;
    }

    /** Invoice lines are looked up through the invoice that approvedOrder created for the order. */
    private long remainingLine(long order, long product) {
        JsonNode lines = expect(call(admin(), HttpMethod.GET,
                "/api/dispatches/remaining?invoiceId=" + invoiceByOrder.get(order), null), 200);
        for (JsonNode line : lines) {
            if (line.get("productId").asLong() == product) {
                return line.get("invoiceItemId").asLong();
            }
        }
        throw new AssertionError("invoice line not found");
    }

    private Map<String, Object> dispatchBody(long order, long line, String quantity) {
        return Map.of("invoiceId", invoiceByOrder.getOrDefault(order, order), "dispatchDate", "2026-11-23",
                "items", List.of(Map.of("invoiceItemId", line, "quantity", new BigDecimal(quantity))));
    }

    /** Sales order ids of the invoices that still have goods to ship. */
    private java.util.Set<Long> openOrderIdsFromInvoices() {
        java.util.Set<Long> ids = new java.util.HashSet<>();
        for (JsonNode open : expect(call(admin(), HttpMethod.GET, "/api/dispatches/open-invoices", null), 200)) {
            long invoice = open.get("invoiceId").asLong();
            ids.add(expect(call(admin(), HttpMethod.GET, "/api/invoices/" + invoice, null), 200)
                    .get("salesOrderId").asLong());
        }
        return ids;
    }

    private Map<String, Object> countBody(long raw, String counted) {
        return Map.of("itemType", "RAW_MATERIAL", "remarks", "Monthly count",
                "lines", List.of(Map.of("itemId", raw, "countedQuantity", new BigDecimal(counted))));
    }

    private String orderStatus(long order) {
        return expect(call(admin(), HttpMethod.GET, "/api/sales-orders/" + order, null), 200).get("status").asText();
    }

    private BigDecimal balance(ItemType type, long itemId) {
        return balanceRow(type, itemId).get("balanceQuantity").decimalValue();
    }

    private JsonNode balanceRow(ItemType type, long itemId) {
        JsonNode rows = expect(call(admin(), HttpMethod.GET, "/api/inventory/balances?itemType=" + type, null), 200);
        for (JsonNode row : rows) {
            if (row.get("itemId").asLong() == itemId) {
                return row;
            }
        }
        throw new AssertionError("no balance row for " + type + " " + itemId);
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
