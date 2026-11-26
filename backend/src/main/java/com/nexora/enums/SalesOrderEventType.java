package com.nexora.enums;

/** Entries in an order's history. The order detail screen shows them in time order. */
public enum SalesOrderEventType {
    SUBMITTED,
    EDITED,
    APPROVED,
    PARTIALLY_APPROVED,
    REJECTED,
    INVOICED,
    INVOICE_CANCELLED,
    DISPATCHED,
    PARTIALLY_DISPATCHED
}