package com.nexora.security;

/**
 * Central role rules, written as Spring Security expressions. Every controller and service method that
 * touches business data uses one of these constants, so the permission matrix is defined in one place.
 * See docs/access-control.md for the full matrix.
 */
public final class Access {

    /** Every signed-in user with at least one role. */
    public static final String ANY_ROLE = "hasAnyRole('SALESMAN','ADMIN','PRODUCTION','AUDITOR','OWNER')";

    public static final String ADMIN = "hasRole('ADMIN')";
    public static final String ADMIN_OR_SALESMAN = "hasAnyRole('ADMIN','SALESMAN')";
    public static final String ADMIN_OR_PRODUCTION = "hasAnyRole('ADMIN','PRODUCTION')";

    /** Customer and sales order reads. Salesmen see only their own orders (enforced in SalesOrderService). */
    public static final String COMMERCIAL_READERS = "hasAnyRole('ADMIN','SALESMAN','AUDITOR','OWNER')";

    /** Stock, BOM, supplier and material reads. Salesmen have no access. */
    public static final String OPERATIONS_READERS = "hasAnyRole('ADMIN','PRODUCTION','AUDITOR','OWNER')";

    /** Invoice reads. Production has no access to invoices. */
    public static final String INVOICE_READERS = "hasAnyRole('ADMIN','AUDITOR','OWNER')";

    /** Product costs and margins. Production is excluded because margins are commercial information. */
    public static final String COSTING_READERS = "hasAnyRole('ADMIN','AUDITOR','OWNER')";
    /** Management reports. Read-only. Production and sales staff use their own screens. */
    public static final String REPORT_READERS = "hasAnyRole('ADMIN','AUDITOR','OWNER')";
    /** Audit trail. */
    public static final String AUDIT_READERS = "hasAnyRole('ADMIN','AUDITOR')";

    private Access() {
    }
}
