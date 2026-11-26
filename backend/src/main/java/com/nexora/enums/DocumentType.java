package com.nexora.enums;

/** Numbered business documents. Each type has its own sequence in every financial year. */
public enum DocumentType {
    INVOICE("INV"),
    CREDIT_NOTE("CN"),
    PAYMENT("PAY");

    private final String prefix;

    DocumentType(String prefix) {
        this.prefix = prefix;
    }

    public String prefix() {
        return prefix;
    }
}