package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.RoleCode;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Probes invalid input against the write and report APIs. Each probe expects a client error (400, 404, 409 or 422)
 * and never a server error (500). Refused writes must leave no stock movement, payment or invoice behind.
 */
class InputValidationQaTest extends AbstractApiTest {

    @Test
    void invalidMasterDataIsRefusedWithAClientError() {
        String admin = token(RoleCode.ADMIN);
        Map<String, Object> customer = new HashMap<>(Map.of("code", code("C"), "name", unique("Probe customer "),
                "customerType", "RETAILER", "billingAddress", "1 Road", "state", "Tamil Nadu", "stateCode", "33",
                "city", "City", "creditLimit", -1, "active", true));
        assertClientError(admin, HttpMethod.POST, "/api/customers", customer);

        Map<String, Object> product = new HashMap<>(productBody());
        product.put("sellingPrice", -10);
        assertClientError(admin, HttpMethod.POST, "/api/products", product);

        Map<String, Object> badGstin = new HashMap<>(probeCustomer());
        badGstin.put("gstin", "NOT-A-GSTIN");
        assertClientError(admin, HttpMethod.POST, "/api/customers", badGstin);

        Map<String, Object> badStateCode = new HashMap<>(probeCustomer());
        badStateCode.put("stateCode", "99");
        assertClientError(admin, HttpMethod.POST, "/api/customers", badStateCode);
    }

    @Test
    void duplicateCodesAreConflicts() {
        String admin = token(RoleCode.ADMIN);
        Map<String, Object> body = new HashMap<>(probeCustomer());
        assertEquals(201, status(admin, HttpMethod.POST, "/api/customers", body));
        assertEquals(409, status(admin, HttpMethod.POST, "/api/customers", body));
    }

    @Test
    void invalidMovementsAreRefusedAndLeaveNoStockBehind() {
        String admin = token(RoleCode.ADMIN);
        long product = productId;
        BigDecimal before = balance(admin, product);

        // More than the stock on hand.
        assertClientError(admin, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", product, "quantity", new BigDecimal("-999999"), "reason", "Probe"));
        // A unit cost on a removal is meaningless.
        assertClientError(admin, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", product, "quantity", new BigDecimal("-1"), "unitCost", new BigDecimal("5"), "reason", "Probe"));
        // A zero quantity is not a movement.
        assertClientError(admin, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", product, "quantity", BigDecimal.ZERO, "reason", "Probe"));
        // An item that does not exist.
        assertClientError(admin, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", 999999999L, "quantity", new BigDecimal("1"), "reason", "Probe"));

        assertEquals(0, before.compareTo(balance(admin, product)), "refused movements change nothing");
    }

    @Test
    void invalidOrdersAndInvoicesAreRefused() {
        String admin = token(RoleCode.ADMIN);
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        assertClientError(salesman, HttpMethod.POST, "/api/sales-orders", Map.of("customerId", customerId,
                "orderDate", "2026-11-25", "items", List.of(Map.of("productId", productId,
                        "quantity", BigDecimal.ZERO))));
        assertClientError(salesman, HttpMethod.POST, "/api/sales-orders", Map.of("customerId", 999999999L,
                "orderDate", "2026-11-25", "items", List.of(Map.of("productId", productId,
                        "quantity", new BigDecimal("1")))));
        assertClientError(admin, HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", 999999999L));
        assertClientError(admin, HttpMethod.GET, "/api/invoices/999999999", null);
        assertClientError(admin, HttpMethod.GET, "/api/production-runs/999999999", null);
    }

    @Test
    void invalidPaymentsAreRefused() {
        String admin = token(RoleCode.ADMIN);
        assertClientError(admin, HttpMethod.POST, "/api/payments", Map.of("customerId", customerId,
                "amount", new BigDecimal("-5"), "paymentDate", "2026-11-25", "mode", "CASH", "allocations", List.of()));
        assertClientError(admin, HttpMethod.POST, "/api/payments", Map.of("customerId", customerId,
                "amount", new BigDecimal("100"), "paymentDate", "2026-11-25", "mode", "CHEQUE",
                "allocations", List.of()));
        assertClientError(admin, HttpMethod.POST, "/api/payments", Map.of("customerId", customerId,
                "amount", new BigDecimal("100"), "paymentDate", "2026-11-25", "mode", "BITCOIN",
                "allocations", List.of()));
        // A payment of 100 with nothing allocated and no advance flag is refused.
        assertClientError(admin, HttpMethod.POST, "/api/payments", Map.of("customerId", customerId,
                "amount", new BigDecimal("100"), "paymentDate", "2026-11-25", "mode", "CASH",
                "allocations", List.of()));
    }

    @Test
    void invalidProductionRunsAreRefused() {
        String admin = token(RoleCode.ADMIN);
        assertClientError(admin, HttpMethod.POST, "/api/production-runs", Map.of("bomId", 999999999L,
                "batchCount", new BigDecimal("1"), "runDate", "2026-11-25"));
        assertClientError(admin, HttpMethod.POST, "/api/production-runs", Map.of("bomId", 999999999L,
                "batchCount", BigDecimal.ZERO, "runDate", "2026-11-25"));
        assertClientError(admin, HttpMethod.POST, "/api/production-runs/999999999/complete", Map.of(
                "goodOutput", new BigDecimal("1"), "labourExpense", BigDecimal.ZERO,
                "gasPowerExpense", BigDecimal.ZERO, "lines", List.of()));
    }

    @Test
    void invalidReportRequestsAreRefused() {
        String admin = token(RoleCode.ADMIN);
        assertClientError(admin, HttpMethod.GET, "/api/reports/no-such-report", null);
        assertClientError(admin, HttpMethod.GET, "/api/reports/sales-register?from=2026-12-01&to=2026-01-01", null);
        assertClientError(admin, HttpMethod.GET, "/api/reports/sales-register/export?format=docx", null);
        assertClientError(admin, HttpMethod.GET, "/api/reports/sales-register?from=not-a-date", null);
        assertClientError(admin, HttpMethod.GET, "/api/dashboard?from=2026-12-01&to=2026-01-01", null);
    }

    @Test
    void malformedRequestsAreClientErrorsNotServerErrors() {
        String admin = token(RoleCode.ADMIN);
        MvcResult malformed = call(admin, HttpMethod.POST, "/api/customers", null);
        assertTrue(malformed.getResponse().getStatus() < 500, "a request with no body is a client error");
        assertTrue(status(admin, HttpMethod.GET, "/api/does-not-exist", null) == 404);
        assertTrue(status(admin, HttpMethod.GET, "/api/invoices?page=-1&size=99999", null) < 500,
                "out-of-range paging is handled");
    }

    // ----- Helpers ---------------------------------------------------------------

    private void assertClientError(String token, HttpMethod method, String url, Object body) {
        int status = status(token, method, url, body);
        assertTrue(status >= 400 && status < 500, () -> method + " " + url + " returned " + status
                + ", expected a client error");
    }

    private Map<String, Object> probeCustomer() {
        return new HashMap<>(Map.of("code", code("C"), "name", unique("Probe customer "), "customerType", "RETAILER",
                "billingAddress", "1 Road", "state", "Tamil Nadu", "stateCode", "33", "city", "City",
                "creditLimit", 0, "active", true));
    }

    private BigDecimal balance(String admin, long product) {
        JsonNode rows = expect(call(admin, HttpMethod.GET, "/api/inventory/balances?itemType=FINISHED_PRODUCT", null));
        for (JsonNode row : rows) {
            if (row.get("itemId").asLong() == product) {
                return row.get("balanceQuantity").decimalValue();
            }
        }
        return BigDecimal.ZERO;
    }

    private JsonNode expect(MvcResult result) {
        return body(result);
    }
}
