package com.nexora.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.enums.RoleCode;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/**
 * Checks each endpoint group against the permission matrix in docs/access-control.md, one role at a time. Every
 * role is tried against every endpoint, so a missing permission or an extra one fails the test.
 *
 * <p>An allowed role must get the success status. Every other role must get 403, and an anonymous caller must
 * get 401. Write requests use fresh bodies, so repeated runs never collide on unique keys.
 */
class RolePermissionMatrixTest extends AbstractApiTest {

    private static final Set<RoleCode> EVERYONE = EnumSet.allOf(RoleCode.class);
    private static final Set<RoleCode> ADMIN_ONLY = EnumSet.of(RoleCode.ADMIN);
    private static final Set<RoleCode> ADMIN_OR_PRODUCTION = EnumSet.of(RoleCode.ADMIN, RoleCode.PRODUCTION);
    private static final Set<RoleCode> ADMIN_OR_SALESMAN = EnumSet.of(RoleCode.ADMIN, RoleCode.SALESMAN);
    private static final Set<RoleCode> COMMERCIAL_READ =
            EnumSet.of(RoleCode.ADMIN, RoleCode.SALESMAN, RoleCode.AUDITOR, RoleCode.OWNER);
    private static final Set<RoleCode> OPERATIONS_READ =
            EnumSet.of(RoleCode.ADMIN, RoleCode.PRODUCTION, RoleCode.AUDITOR, RoleCode.OWNER);
    private static final Set<RoleCode> INVOICE_READ = EnumSet.of(RoleCode.ADMIN, RoleCode.AUDITOR, RoleCode.OWNER);
    private static final Set<RoleCode> AUDIT_READ = EnumSet.of(RoleCode.ADMIN, RoleCode.AUDITOR);

    @Test
    void userAdministrationIsAdminOnly() {
        read("/api/users", ADMIN_ONLY);
        write(HttpMethod.POST, "/api/users", () -> userCreateBody(RoleCode.SALESMAN), ADMIN_ONLY, 201);
        assertThat(status(null, HttpMethod.GET, "/api/users", null)).isEqualTo(401);
    }

    @Test
    void referenceDataIsReadByEveryRoleAndWrittenByAdminsOnly() {
        read("/api/reference/units", EVERYONE);
        read("/api/reference/product-categories", EVERYONE);
        write(HttpMethod.POST, "/api/reference/units", this::unitBody, ADMIN_ONLY, 201);
    }

    @Test
    void customersAreReadByCommercialRolesAndWrittenBySalesmenAndAdmins() {
        read("/api/customers", COMMERCIAL_READ);
        write(HttpMethod.POST, "/api/customers", this::customerBody, ADMIN_OR_SALESMAN, 201);
    }

    @Test
    void suppliersAreReadByOperationsRolesAndWrittenByAdminsOnly() {
        read("/api/suppliers", OPERATIONS_READ);
        write(HttpMethod.POST, "/api/suppliers", this::supplierBody, ADMIN_ONLY, 201);
    }

    @Test
    void productsAreReadByEveryRoleAndWrittenByAdminsOnly() {
        read("/api/products", EVERYONE);
        write(HttpMethod.POST, "/api/products", this::productBody, ADMIN_ONLY, 201);
    }

    @Test
    void materialsAreReadByOperationsRolesAndWrittenByAdminsAndProduction() {
        read("/api/raw-materials", OPERATIONS_READ);
        read("/api/packaging-materials", OPERATIONS_READ);
        write(HttpMethod.POST, "/api/raw-materials", this::materialBody, ADMIN_OR_PRODUCTION, 201);
    }

    @Test
    void bomsAreReadByOperationsRolesAndWrittenByAdminsAndProduction() {
        read("/api/boms", OPERATIONS_READ);
        write(HttpMethod.POST, "/api/boms", this::bomBody, ADMIN_OR_PRODUCTION, 201);
    }

    @Test
    void stockBalancesAreReadByOperationsRoles() {
        read("/api/inventory/balances", OPERATIONS_READ);
    }

    @Test
    void stockAdjustmentsAreMadeByAdminsAndProductionOnly() {
        // Auditors and owners are read-only, so they get 403 on every stock write.
        write(HttpMethod.POST, "/api/inventory/adjustments", this::adjustmentBody, ADMIN_OR_PRODUCTION, 201);
    }

    @Test
    void auditTrailIsReadByAdminsAndAuditorsOnly() {
        read("/api/audit-logs", AUDIT_READ);
    }

    @Test
    void salesOrdersAreReadByCommercialRolesAndCreatedBySalesmenAndAdmins() {
        read("/api/sales-orders", COMMERCIAL_READ);
        write(HttpMethod.POST, "/api/sales-orders", this::orderBody, ADMIN_OR_SALESMAN, 201);
    }

    @Test
    void onlyAdminsApproveOrders() {
        for (RoleCode role : RoleCode.values()) {
            long orderId = createOrderAsSalesman();
            int expected = role == RoleCode.ADMIN ? 200 : 403;
            assertThat(status(token(role), HttpMethod.POST, "/api/sales-orders/" + orderId + "/approve", null))
                    .as("approve by %s", role).isEqualTo(expected);
        }
    }

    @Test
    void onlyAdminsRejectOrders() {
        for (RoleCode role : RoleCode.values()) {
            long orderId = createOrderAsSalesman();
            int expected = role == RoleCode.ADMIN ? 200 : 403;
            assertThat(status(token(role), HttpMethod.POST, "/api/sales-orders/" + orderId + "/reject", null))
                    .as("reject by %s", role).isEqualTo(expected);
        }
    }

    @Test
    void invoicesAreReadByAdminsAuditorsAndOwnersOnly() {
        read("/api/invoices", INVOICE_READ);
    }

    @Test
    void onlyAdminsIssueInvoicesAndCancelThem() {
        // A missing order id passes validation, so ADMIN gets 404 (the role check passed) and others get 403.
        write(HttpMethod.POST, "/api/invoices", () -> Map.of("salesOrderId", 999999999L), ADMIN_ONLY, 404);
        for (RoleCode role : RoleCode.values()) {
            int expected = role == RoleCode.ADMIN ? 404 : 403;
            assertThat(status(token(role), HttpMethod.POST, "/api/invoices/999999999/cancel",
                    Map.of("reason", "Raised in error")))
                    .as("cancel invoice by %s", role).isEqualTo(expected);
        }
    }

    // ----- Helpers -------------------------------------------------------------

    /** GET endpoint: allowed roles get 200, all others get 403. */
    private void read(String url, Set<RoleCode> allowed) {
        write(HttpMethod.GET, url, null, allowed, 200);
    }

    /** Write endpoint: allowed roles get the success status, all others get 403. */
    private void write(HttpMethod method, String url, Supplier<Object> body, Set<RoleCode> allowed, int success) {
        for (RoleCode role : RoleCode.values()) {
            Object payload = body == null ? null : body.get();
            int actual = status(token(role), method, url, payload);
            int expected = allowed.contains(role) ? success : 403;
            assertThat(actual).as("%s %s as %s", method, url, role).isEqualTo(expected);
        }
    }
}
