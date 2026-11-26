package com.nexora.enums;

/**
 * Ledger movement types. Each type fixes its source document kind and the sign of its quantity,
 * so every stock change follows the same rules wherever it originates.
 */
public enum StockMovementType {

    OPENING_STOCK(StockSourceType.OPENING, Sign.IN),
    PURCHASE_RECEIPT(StockSourceType.PURCHASE, Sign.IN),
    PRODUCTION_ISSUE(StockSourceType.PRODUCTION_RUN, Sign.OUT),
    PRODUCTION_OUTPUT(StockSourceType.PRODUCTION_RUN, Sign.IN),
    PRODUCTION_WASTAGE(StockSourceType.PRODUCTION_RUN, Sign.OUT),
    SALES_DISPATCH(StockSourceType.DISPATCH, Sign.OUT),
    SALES_RETURN(StockSourceType.SALES_RETURN, Sign.IN),
    STOCK_ADJUSTMENT(StockSourceType.ADJUSTMENT, Sign.ANY);

    /** Required sign of the quantity for this movement type. */
    public enum Sign {
        IN,
        OUT,
        ANY
    }

    private final StockSourceType sourceType;
    private final Sign sign;

    StockMovementType(StockSourceType sourceType, Sign sign) {
        this.sourceType = sourceType;
        this.sign = sign;
    }

    public StockSourceType sourceType() {
        return sourceType;
    }

    public Sign sign() {
        return sign;
    }
}
