package com.nexora.exception;

/**
 * Thrown when a request breaks a business rule, for example insufficient stock
 * or an invoice that is already posted. Mapped to HTTP 422.
 */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
