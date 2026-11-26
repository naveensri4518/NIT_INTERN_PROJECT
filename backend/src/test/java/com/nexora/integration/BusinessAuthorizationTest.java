package com.nexora.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.enums.RoleCode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/**
 * Object-level rules: a salesman sees only their own orders, production cannot touch invoices, auditors and owners
 * are read-only, and an invoice is created from an approved order only.
 */
class BusinessAuthorizationTest extends AbstractApiTest {

    @Test
    void salesmanCannotReadAnotherSalesmansOrder() {
        String owner = newAccount(RoleCode.SALESMAN);
        String stranger = newAccount(RoleCode.SALESMAN);
        long orderId = createOrderAs(owner);

        assertThat(status(tokenFor(owner), HttpMethod.GET, "/api/sales-orders/" + orderId, null)).isEqualTo(200);
        // "Not found" rather than "forbidden", so order numbers cannot be probed.
        assertThat(status(tokenFor(stranger), HttpMethod.GET, "/api/sales-orders/" + orderId, null)).isEqualTo(404);
    }

    @Test
    void salesmanListContainsOnlyTheirOwnOrders() {
        String salesman = newAccount(RoleCode.SALESMAN);
        String other = newAccount(RoleCode.SALESMAN);
        long mine = createOrderAs(salesman);
        long theirs = createOrderAs(other);

        var result = call(tokenFor(salesman), HttpMethod.GET, "/api/sales-orders?size=100", null);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        body(result).get("content").forEach(order -> {
            ids.add(order.get("id").asLong());
            assertThat(order.get("createdBy").asText()).isEqualTo(salesman);
        });
        assertThat(ids).contains(mine).doesNotContain(theirs);
    }

    @Test
    void salesmanCannotApproveTheirOwnOrder() {
        String salesman = newAccount(RoleCode.SALESMAN);
        long orderId = createOrderAs(salesman);
        assertThat(status(tokenFor(salesman), HttpMethod.POST, "/api/sales-orders/" + orderId + "/approve", null))
                .isEqualTo(403);
    }

    @Test
    void auditorAndOwnerCanReadEveryOrderButNotChangeIt() {
        long orderId = createOrderAs(newAccount(RoleCode.SALESMAN));
        assertThat(status(token(RoleCode.AUDITOR), HttpMethod.GET, "/api/sales-orders/" + orderId, null)).isEqualTo(200);
        assertThat(status(token(RoleCode.OWNER), HttpMethod.GET, "/api/sales-orders/" + orderId, null)).isEqualTo(200);
        assertThat(status(token(RoleCode.AUDITOR), HttpMethod.POST, "/api/sales-orders/" + orderId + "/approve", null))
                .isEqualTo(403);
        assertThat(status(token(RoleCode.OWNER), HttpMethod.POST, "/api/sales-orders/" + orderId + "/reject", null))
                .isEqualTo(403);
    }

    @Test
    void orderPricesComeFromTheProductMasterNotFromTheClient() {
        String salesman = newAccount(RoleCode.SALESMAN);
        var result = call(tokenFor(salesman), HttpMethod.POST, "/api/sales-orders", java.util.Map.of(
                "customerId", customerId, "orderDate", "2026-11-25",
                "items", java.util.List.of(java.util.Map.of("productId", productId, "quantity", 2,
                        "unitPrice", 1, "gstRate", 0))));
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        // The product sells at 100 with 5% GST, so 2 units are 200 taxable and 10 tax, regardless of the client's values.
        assertThat(body(result).get("taxableTotal").decimalValue().compareTo(new java.math.BigDecimal("200.00")))
                .isZero();
        assertThat(body(result).get("taxTotal").decimalValue().compareTo(new java.math.BigDecimal("10.00")))
                .isZero();
    }

    @Test
    void approvedOrderIsInvoicedOnceByAnAdministrator() {
        long orderId = createApprovedOrder();
        var first = call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/invoices",
                java.util.Map.of("salesOrderId", orderId));
        assertThat(first.getResponse().getStatus()).isEqualTo(201);
        // Customer is in the company's state, so the tax splits into CGST and SGST with no IGST.
        assertThat(body(first).get("cgstTotal").decimalValue().signum()).isPositive();
        assertThat(body(first).get("igstTotal").decimalValue().signum()).isZero();

        assertThat(status(token(RoleCode.ADMIN), HttpMethod.POST, "/api/invoices",
                java.util.Map.of("salesOrderId", orderId))).isEqualTo(409);
    }

    @Test
    void draftOrdersCannotBeInvoiced() {
        long orderId = createOrderAs(newAccount(RoleCode.SALESMAN));
        assertThat(status(token(RoleCode.ADMIN), HttpMethod.POST, "/api/invoices",
                java.util.Map.of("salesOrderId", orderId))).isEqualTo(422);
    }

    @Test
    void productionCannotReadOrModifyInvoices() {
        var issued = call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/invoices",
                java.util.Map.of("salesOrderId", createApprovedOrder()));
        long invoiceId = body(issued).get("id").asLong();

        assertThat(status(token(RoleCode.PRODUCTION), HttpMethod.GET, "/api/invoices", null)).isEqualTo(403);
        assertThat(status(token(RoleCode.PRODUCTION), HttpMethod.GET, "/api/invoices/" + invoiceId, null))
                .isEqualTo(403);
        assertThat(status(token(RoleCode.PRODUCTION), HttpMethod.POST, "/api/invoices/" + invoiceId + "/cancel",
                java.util.Map.of("reason", "Raised in error")))
                .isEqualTo(403);
        assertThat(status(token(RoleCode.PRODUCTION), HttpMethod.POST, "/api/invoices",
                java.util.Map.of("salesOrderId", createApprovedOrder()))).isEqualTo(403);
    }

    @Test
    void auditorsAndOwnersReadInvoicesWithoutChangingThem() {
        var issued = call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/invoices",
                java.util.Map.of("salesOrderId", createApprovedOrder()));
        long invoiceId = body(issued).get("id").asLong();

        assertThat(status(token(RoleCode.AUDITOR), HttpMethod.GET, "/api/invoices/" + invoiceId, null)).isEqualTo(200);
        assertThat(status(token(RoleCode.OWNER), HttpMethod.GET, "/api/invoices/" + invoiceId, null)).isEqualTo(200);
        assertThat(status(token(RoleCode.AUDITOR), HttpMethod.POST, "/api/invoices/" + invoiceId + "/cancel",
                java.util.Map.of("reason", "Raised in error")))
                .isEqualTo(403);
        assertThat(status(token(RoleCode.OWNER), HttpMethod.POST, "/api/invoices/" + invoiceId + "/cancel",
                java.util.Map.of("reason", "Raised in error")))
                .isEqualTo(403);
    }

    @Test
    void adminCancelsIssuedInvoiceOnce() {
        var issued = call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/invoices",
                java.util.Map.of("salesOrderId", createApprovedOrder()));
        String url = "/api/invoices/" + body(issued).get("id").asLong() + "/cancel";
        java.util.Map<String, Object> reason = java.util.Map.of("reason", "Raised in error");
        assertThat(status(token(RoleCode.ADMIN), HttpMethod.POST, url, reason)).isEqualTo(200);
        assertThat(status(token(RoleCode.ADMIN), HttpMethod.POST, url, reason)).isEqualTo(409);
    }

    /** Creates a DRAFT order as the given salesman account, using the shared customer and product. */
    private long createOrderAs(String username) {
        var result = call(tokenFor(username), HttpMethod.POST, "/api/sales-orders", orderBody());
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        return body(result).get("id").asLong();
    }
}
