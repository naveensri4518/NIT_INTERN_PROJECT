package com.nexora.service;

import com.nexora.exception.FieldValidationException;
import com.nexora.util.GstRules;
import com.nexora.util.IndianStates;
import com.nexora.util.Values;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.stream.Collectors;

/** Field rules shared by the master data services. Each failure names the field so the UI can show it there. */
final class MasterRules {

    private MasterRules() {
    }

    static String code(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    static String gstin(String raw) {
        String value = Values.nullIfBlank(raw);
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }

    /** The state name must be the one registered for the state code, so the two cannot disagree. */
    static void requireStateMatchesCode(String stateCode, String stateName) {
        String expected = IndianStates.nameForCode(stateCode)
                .orElseThrow(() -> new FieldValidationException("stateCode", "is not a recognised GST state code"));
        if (!expected.equalsIgnoreCase(stateName.trim())) {
            throw new FieldValidationException("state", "does not match state code " + stateCode + " (" + expected + ")");
        }
    }

    /** A GSTIN starts with the state code of its registration, so the two must agree. */
    static void requireGstinMatchesState(String gstin, String stateCode) {
        if (gstin == null) {
            return;
        }
        if (!GstRules.isValidGstin(gstin)) {
            throw new FieldValidationException("gstin", "must be a valid 15-character GSTIN");
        }
        if (!GstRules.gstinMatchesState(gstin, stateCode)) {
            throw new FieldValidationException("gstin",
                    "state code " + gstin.substring(0, 2) + " in the GSTIN does not match the selected state code " + stateCode);
        }
    }

    static void requireContact(String phone, String email) {
        if (Values.nullIfBlank(phone) == null && Values.nullIfBlank(email) == null) {
            throw new FieldValidationException("phone", "enter a phone number or an email address");
        }
    }

    static void requireGstRate(BigDecimal rate, String field) {
        if (!GstRules.isAllowedRate(rate)) {
            throw new FieldValidationException(field, "must be one of the GST rates in use: "
                    + GstRules.ALLOWED_RATES.stream().map(BigDecimal::toPlainString).collect(Collectors.joining(", ")));
        }
    }

    static void requireActive(boolean active, String field, String label) {
        if (!active) {
            throw new FieldValidationException(field, label + " is inactive. Choose an active record.");
        }
    }
}