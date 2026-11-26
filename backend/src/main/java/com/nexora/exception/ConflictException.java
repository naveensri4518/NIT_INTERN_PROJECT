package com.nexora.exception;

/**
 * Thrown when a request would create a duplicate of a unique business key, for example a code or GSTIN that already
 * exists. Mapped to HTTP 409.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
