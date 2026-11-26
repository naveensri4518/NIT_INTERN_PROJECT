package com.nexora.enums;

/**
 * Sales order lifecycle. A salesman submits an order. An administrator approves or rejects it. An approved order is
 * invoiced, then dispatched, in full or in part.
 */
public enum SalesOrderStatus {
    SUBMITTED,
    APPROVED,
    REJECTED,
    INVOICED,
    PARTIALLY_DISPATCHED,
    DISPATCHED
}