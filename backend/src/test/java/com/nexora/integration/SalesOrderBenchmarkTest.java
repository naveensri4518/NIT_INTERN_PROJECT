package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 * NIT sales benchmark. Retailer A (Tamil Nadu) orders 150 Murukku 200 g packets at ₹50. Distributor B (Karnataka)
 * orders 120. Finished goods are 238 after production, so B is 32 short once A is approved. Each test creates its
 * own customers, product and salesmen, so results do not depend on seed data.
 */
class SalesOrderBenchmarkTest extends AbstractApiTest {

    private static final String ORDER_DATE = "2026-11-25";

    @Test
    void retailerAAndDistributorBFollowTheStockLogicOfTheBenchmark() {
        String salesmanOne = newAccount(RoleCode.SALESMAN);
        String salesmanTwo = newAccount(RoleCode.SALESMAN);
        String salesOne = tokenFor(salesmanOne);
        String salesTwo = tokenFor(salesmanTwo);
        String admin = token(RoleCode.ADMIN);

        long retailer = customer("RETAILER", "Tamil Nadu", "33");
        long distributor = customer("DISTRIBUTOR", "Karnataka", "29");
        long product = benchmarkProduct();
        adjust(admin, product, "238");

        // Retailer A: the salesman sees the price and the stock before submitting.
        JsonNode quote = quote(salesOne, retailer, product);
        assertDecimal("50", quote.get("unitPrice").decimalValue());
        assertDecimal("238", quote.get("availableQuantity").decimalValue());
        assertTrue(quote.get("inStock").asBoolean());

        JsonNode orderA = expect(call(salesOne, HttpMethod.POST, "/api/sales-orders",
                order(retailer, product, "150")), 201);
        assertEquals("SUBMITTED", orderA.get("status").asText());
        assertDecimal("7875", orderA.get("grandTotal").decimalValue());
        long a = orderA.get("id").asLong();

        JsonNode availabilityA = expect(call(admin, HttpMethod.GET, "/api/sales-orders/" + a + "/availability", null), 200);
        assertTrue(availabilityA.get("sufficient").asBoolean());
        expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + a + "/approve", null), 200);

        // Distributor B: after A is approved, 238 − 150 = 88 is available, so 120 is 32 short.
        long b = expect(call(salesTwo, HttpMethod.POST, "/api/sales-orders",
                order(distributor, product, "120")), 201).get("id").asLong();
        JsonNode availabilityB = expect(call(admin, HttpMethod.GET, "/api/sales-orders/" + b + "/availability", null), 200);
        assertFalse(availabilityB.get("sufficient").asBoolean());
        JsonNode lineB = availabilityB.get("lines").get(0);
        assertDecimal("238", lineB.get("onHand").decimalValue());
        assertDecimal("150", lineB.get("reservedByOtherOrders").decimalValue());
        assertDecimal("88", lineB.get("available").decimalValue());
        assertDecimal("32", lineB.get("shortage").decimalValue());

        // Not approved silently: the refusal names the shortage and B stays submitted.
        MvcResult refused = call(admin, HttpMethod.POST, "/api/sales-orders/" + b + "/approve", null);
        assertEquals(422, refused.getResponse().getStatus());
        assertTrue(body(refused).get("detail").asText().contains("shortage 32"));
        assertEquals("SUBMITTED", order(b, admin).get("status").asText());

        // Partial fulfilment needs an explicit authorisation and a reason.
        assertEquals(400, status(admin, HttpMethod.POST, "/api/sales-orders/" + b + "/approve",
                Map.of("partialFulfilmentAuthorised", true)));

        // Retailer A is invoiced, and the invoice carries CGST and SGST of 187.50 each on 7,500.
        long invoiceA = expect(call(admin, HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", a)), 201)
                .get("id").asLong();
        JsonNode invoiceDetailA = expect(call(admin, HttpMethod.GET, "/api/invoices/" + invoiceA, null), 200);
        assertDecimal("7500", invoiceDetailA.get("taxableTotal").decimalValue());
        assertDecimal("187.50", invoiceDetailA.get("cgstTotal").decimalValue());
        assertDecimal("187.50", invoiceDetailA.get("sgstTotal").decimalValue());
        assertDecimal("7875", invoiceDetailA.get("grandTotal").decimalValue());

        // Retailer A dispatches 150 packets against the invoice. Stock falls to 88.
        JsonNode dispatch = expect(call(admin, HttpMethod.POST, "/api/dispatches", Map.of("invoiceId", invoiceA,
                "dispatchDate", ORDER_DATE, "items", List.of(Map.of("invoiceItemId",
                        invoiceDetailA.get("lines").get(0).get("id").asLong(), "quantity", new BigDecimal("150"))))), 201);
        assertEquals("DISPATCHED", dispatch.get("status").asText());
        assertDecimal("88", balance(admin, product));
        assertEquals("DISPATCHED", order(a, admin).get("status").asText());

        // B approved in part: 120 is cut to the 88 available, and the original is kept on the line.
        JsonNode approvedB = expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + b + "/approve",
                Map.of("partialFulfilmentAuthorised", true,
                        "partialFulfilmentReason", "Customer agreed to 88 now, balance next week")), 200);
        assertEquals("APPROVED", approvedB.get("status").asText());
        assertTrue(approvedB.get("partialFulfilmentAuthorised").asBoolean());
        JsonNode lineApproved = approvedB.get("items").get(0);
        assertDecimal("88", lineApproved.get("quantity").decimalValue());
        assertDecimal("120", lineApproved.get("originalQuantity").decimalValue());
        assertDecimal("4620", approvedB.get("grandTotal").decimalValue());
        assertTrue(eventTypes(approvedB).contains("PARTIALLY_APPROVED"));

        // Invoicing moves the order on. Then the 88 packets are dispatched.
        JsonNode invoiced = expect(call(admin, HttpMethod.POST, "/api/invoices",
                Map.of("salesOrderId", b)), 201);
        assertEquals("ISSUED", invoiced.get("status").asText());
        assertEquals("INVOICED", order(b, admin).get("status").asText());
        assertEquals(invoiced.get("invoiceNo").asText(), order(b, admin).get("invoiceNo").asText());

        expect(call(admin, HttpMethod.POST, "/api/dispatches", Map.of("invoiceId", invoiced.get("id").asLong(),
                "dispatchDate", ORDER_DATE, "items", List.of(Map.of("invoiceItemId",
                        invoiced.get("lines").get(0).get("id").asLong(), "quantity", new BigDecimal("88"))))), 201);
        assertDecimal("0", balance(admin, product));
        JsonNode finalB = order(b, admin);
        assertEquals("DISPATCHED", finalB.get("status").asText());
        assertTrue(eventTypes(finalB).containsAll(List.of("SUBMITTED", "PARTIALLY_APPROVED", "INVOICED", "DISPATCHED")));

        // Customer-wise sales for the administrator: both customers, approved and later orders only.
        JsonNode sales = expect(call(admin, HttpMethod.GET, "/api/sales-orders/customer-sales", null), 200);
        assertDecimal("7875", salesFor(sales, retailer).get("salesValue").decimalValue());
        assertDecimal("4620", salesFor(sales, distributor).get("salesValue").decimalValue());
        assertEquals(1, salesFor(sales, retailer).get("orderCount").asInt());

        // Each salesman sees only their own orders and customers.
        assertEquals(404, status(salesOne, HttpMethod.GET, "/api/sales-orders/" + b, null));
        JsonNode ownSales = expect(call(salesOne, HttpMethod.GET, "/api/sales-orders/customer-sales", null), 200);
        assertEquals(1, ownSales.get("customers").size());
        assertEquals(retailer, ownSales.get("customers").get(0).get("customerId").asLong());
        JsonNode ownOrders = expect(call(salesOne, HttpMethod.GET, "/api/sales-orders", null), 200);
        for (JsonNode row : ownOrders.get("content")) {
            assertEquals(salesmanOne, row.get("createdBy").asText());
        }
    }

    @Test
    void adminCanEditAPriceOnlyWithAReasonAndTheChangeIsRecorded() {
        String admin = token(RoleCode.ADMIN);
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        long customer = customer("RETAILER", "Tamil Nadu", "33");
        long product = benchmarkProduct();
        adjust(admin, product, "100");
        long order = expect(call(salesman, HttpMethod.POST, "/api/sales-orders", order(customer, product, "10")), 201)
                .get("id").asLong();

        Map<String, Object> repriced = Map.of("lines", List.of(Map.of("productId", product,
                "quantity", new BigDecimal("10"), "unitPrice", new BigDecimal("45"))));
        assertEquals(400, status(admin, HttpMethod.PUT, "/api/sales-orders/" + order + "/lines", repriced));

        Map<String, Object> withReason = new HashMap<>(repriced);
        withReason.put("reason", "Bulk discount approved by owner");
        JsonNode edited = expect(call(admin, HttpMethod.PUT, "/api/sales-orders/" + order + "/lines", withReason), 200);
        JsonNode line = edited.get("items").get(0);
        assertDecimal("45", line.get("unitPrice").decimalValue());
        assertDecimal("50", line.get("originalUnitPrice").decimalValue());
        assertTrue(eventTypes(edited).contains("EDITED"));

        // A salesman cannot edit, approve or reject.
        assertEquals(403, status(salesman, HttpMethod.PUT, "/api/sales-orders/" + order + "/lines", withReason));
        assertEquals(403, status(salesman, HttpMethod.POST, "/api/sales-orders/" + order + "/approve", null));
        assertEquals(403, status(salesman, HttpMethod.GET, "/api/sales-orders/" + order + "/availability", null));
    }

    @Test
    void rejectedOrdersCannotBeApprovedAndTheReasonIsKept() {
        String admin = token(RoleCode.ADMIN);
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        long customer = customer("RETAILER", "Tamil Nadu", "33");
        long product = benchmarkProduct();
        adjust(admin, product, "100");
        long order = expect(call(salesman, HttpMethod.POST, "/api/sales-orders", order(customer, product, "5")), 201)
                .get("id").asLong();

        JsonNode rejected = expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + order + "/reject",
                Map.of("reason", "Customer credit limit reached")), 200);
        assertEquals("REJECTED", rejected.get("status").asText());
        assertEquals("Customer credit limit reached", rejected.get("rejectionReason").asText());
        assertEquals(422, status(admin, HttpMethod.POST, "/api/sales-orders/" + order + "/approve", null));
    }

    @Test
    void productSearchReturnsPricedProductsForTheCustomer() {
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        long customer = customer("RETAILER", "Tamil Nadu", "33");
        long product = benchmarkProduct();
        JsonNode results = expect(call(salesman, HttpMethod.GET,
                "/api/sales/products?customerId=" + customer + "&q=" + sku(product), null), 200);
        assertEquals(1, results.size());
        assertEquals("PRODUCT_MASTER", results.get(0).get("priceSource").asText());
        assertDecimal("50", results.get(0).get("unitPrice").decimalValue());
    }

    // ----- Helpers --------------------------------------------------------------

    private long customer(String type, String state, String stateCode) {
        Map<String, Object> body = Map.of("code", code("C"), "name", "Customer " + unique("c"), "customerType", type,
                "billingAddress", "1 Market Road", "state", state, "stateCode", stateCode,
                "city", "Chennai", "creditLimit", 0, "active", true);
        return expect(call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/customers", body), 201).get("id").asLong();
    }

    /** Murukku 200 g at ₹50 with 5 % GST, the benchmark price. */
    private long benchmarkProduct() {
        Map<String, Object> body = new HashMap<>(productBody());
        body.put("sellingPrice", 50);
        body.put("gstRate", 5);
        return expect(call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/products", body), 201).get("id").asLong();
    }

    private static Map<String, Object> order(long customer, long product, String quantity) {
        return Map.of("customerId", customer, "orderDate", ORDER_DATE,
                "items", List.of(Map.of("productId", product, "quantity", new BigDecimal(quantity))));
    }

    private JsonNode quote(String token, long customer, long product) {
        JsonNode results = expect(call(token, HttpMethod.GET,
                "/api/sales/products?customerId=" + customer + "&q=" + sku(product), null), 200);
        return results.get(0);
    }

    private String sku(long product) {
        return expect(call(token(RoleCode.ADMIN), HttpMethod.GET, "/api/products/" + product, null), 200)
                .get("sku").asText();
    }

    private void adjust(String token, long product, String quantity) {
        expect(call(token, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", product, "quantity", new BigDecimal(quantity), "reason", "Finished goods count")), 201);
    }

    private BigDecimal balance(String token, long product) {
        JsonNode rows = expect(call(token, HttpMethod.GET, "/api/inventory/balances?itemType=FINISHED_PRODUCT", null), 200);
        for (JsonNode row : rows) {
            if (row.get("itemId").asLong() == product) {
                return row.get("balanceQuantity").decimalValue();
            }
        }
        throw new AssertionError("no balance for product " + product);
    }

    private JsonNode order(long id, String token) {
        return expect(call(token, HttpMethod.GET, "/api/sales-orders/" + id, null), 200);
    }

    /** Id of the first line of an order. */
    private long lineId(long order) {
        return order(order, token(RoleCode.ADMIN)).get("items").get(0).get("id").asLong();
    }

    private static List<String> eventTypes(JsonNode order) {
        List<String> types = new ArrayList<>();
        order.get("events").forEach(event -> types.add(event.get("eventType").asText()));
        return types;
    }

    private static JsonNode salesFor(JsonNode sales, long customer) {
        for (JsonNode row : sales.get("customers")) {
            if (row.get("customerId").asLong() == customer) {
                return row;
            }
        }
        throw new AssertionError("no sales row for customer " + customer);
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));
        return body(result);
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)), () -> "expected " + expected + " but was " + actual);
    }
}
