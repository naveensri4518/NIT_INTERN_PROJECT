package com.nexora.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Invalid input found by a service rule (for example a GSTIN whose state code differs from the state). Carries one
 * message per field so the UI can show each error next to its input. Mapped to HTTP 400.
 */
public class FieldValidationException extends RuntimeException {

    private final Map<String, String> fieldErrors;

    public FieldValidationException(String field, String message) {
        this(Collections.singletonMap(field, message));
    }

    public FieldValidationException(Map<String, String> fieldErrors) {
        super("Request validation failed.");
        this.fieldErrors = new LinkedHashMap<>(fieldErrors);
    }

    public Map<String, String> fieldErrors() {
        return Collections.unmodifiableMap(fieldErrors);
    }
}