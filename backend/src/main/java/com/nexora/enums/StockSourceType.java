package com.nexora.enums;

/**
 * Kind of business document that caused a stock movement.
 * The document number is stored on each movement, and source_id links to the record when one exists.
 */
public enum StockSourceType {
    OPENING,
    PURCHASE,
    PRODUCTION_RUN,
    DISPATCH,
    SALES_RETURN,
    ADJUSTMENT
}
