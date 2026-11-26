package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.RoleCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Audit trail: invoice and production-run changes carry the values before and after, the trail reads them back, the
 * table cannot be changed, and auditors cannot change business records.
 */
class AuditTrailTest extends AbstractApiTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void invoiceIssueAndCancellationRecordTheValuesBeforeAndAfter() {
        long order = createApprovedOrder();
        long invoice = expect(call(admin(), HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201)
                .get("id").asLong();
        expect(call(admin(), HttpMethod.POST, "/api/invoices/" + invoice + "/cancel",
                Map.of("reason", "Entered against the wrong order")), 200);

        JsonNode trail = trail("INVOICE", invoice);
        JsonNode issued = action(trail, "INVOICE_ISSUED");
        assertTrue(issued.get("beforeValues").isNull(), "a creation has no previous values");
        assertEquals("ISSUED", issued.get("afterValues").get("status").asText());

        JsonNode cancelled = action(trail, "INVOICE_CANCELLED");
        assertEquals("ISSUED", cancelled.get("beforeValues").get("status").asText());
        assertEquals("CANCELLED", cancelled.get("afterValues").get("status").asText());
        assertEquals("Entered against the wrong order", cancelled.get("afterValues").get("cancelReason").asText());
        assertEquals(accounts.get(RoleCode.ADMIN), cancelled.get("username").asText());
    }

    @Test
    void productionRunPlanningAndCompletionRecordTheRunAndItsActuals() {
        long bom = bomFor(productId, rawMaterialId, "2", "10");
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "RAW_MATERIAL",
                "itemId", rawMaterialId, "quantity", new BigDecimal("100"), "reason", "Stock for run audit test")), 201);
        long run = expect(call(admin(), HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal("1"), "runDate", today().toString(), "supervisorName", "Shift A")), 201)
                .get("id").asLong();
        expect(call(admin(), HttpMethod.POST, "/api/production-runs/" + run + "/complete", Map.of(
                "goodOutput", new BigDecimal("8"), "labourExpense", new BigDecimal("50"),
                "gasPowerExpense", new BigDecimal("20"), "lines", actualsFor(run, "2.5"))), 200);

        JsonNode trail = trail("PRODUCTION_RUN", run);
        JsonNode planned = action(trail, "PRODUCTION_RUN_PLANNED");
        assertEquals("PLANNED", planned.get("afterValues").get("status").asText());

        JsonNode completed = action(trail, "PRODUCTION_RUN_COMPLETED");
        assertEquals("PLANNED", completed.get("beforeValues").get("status").asText());
        assertEquals("COMPLETED", completed.get("afterValues").get("status").asText());
        assertEquals(0, completed.get("afterValues").get("producedQuantity").decimalValue()
                .compareTo(new BigDecimal("8")));
        JsonNode actual = null;
        for (JsonNode line : completed.get("afterValues").get("lines")) {
            if (line.get("itemId").asLong() == rawMaterialId) {
                actual = line;
            }
        }
        assertTrue(actual != null, "the raw material line is in the completion record");
        assertEquals(0, actual.get("actualIssuedQuantity").decimalValue().compareTo(new BigDecimal("2.5")));
        assertEquals(0, completed.get("afterValues").get("labourExpense").decimalValue()
                .compareTo(new BigDecimal("50")));
    }

    @Test
    void auditEntriesCannotBeUpdatedOrDeletedInTheDatabase() {
        long order = createApprovedOrder();
        expect(call(admin(), HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201);
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE audit_logs SET action = 'TAMPERED' WHERE action = 'INVOICE_ISSUED' ORDER BY id DESC LIMIT 1"));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "DELETE FROM audit_logs WHERE action = 'INVOICE_ISSUED' ORDER BY id DESC LIMIT 1"));
    }

    @Test
    void auditListFiltersByRecordAndAction() {
        long order = createApprovedOrder();
        long invoice = expect(call(admin(), HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201)
                .get("id").asLong();
        JsonNode page = expect(call(token(RoleCode.AUDITOR), HttpMethod.GET,
                "/api/audit-logs?entityType=INVOICE&entityId=" + invoice + "&action=INVOICE_ISSUED", null), 200);
        assertEquals(1, page.get("totalElements").asInt());
        assertEquals(invoice, Long.parseLong(page.get("content").get(0).get("entityId").asText()));
    }

    @Test
    void auditorsReadReportsAndAuditButCannotChangeBusinessRecords() {
        long order = createApprovedOrder();
        long invoice = expect(call(admin(), HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201)
                .get("id").asLong();
        String auditor = token(RoleCode.AUDITOR);

        assertEquals(200, status(auditor, HttpMethod.GET, "/api/reports/sales-register", null));
        assertEquals(200, status(auditor, HttpMethod.GET, "/api/audit-logs", null));
        assertEquals(200, status(auditor, HttpMethod.GET, "/api/invoices/" + invoice, null));

        assertEquals(403, status(auditor, HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)));
        assertEquals(403, status(auditor, HttpMethod.POST, "/api/invoices/" + invoice + "/cancel",
                Map.of("reason", "Auditor attempt")));
        // Bodies are complete, so validation passes and the role check is what refuses the request.
        assertEquals(403, status(auditor, HttpMethod.POST, "/api/payments", Map.of("customerId", customerId,
                "amount", new BigDecimal("10"), "paymentDate", today().toString(), "mode", "CASH",
                "allocations", List.of())));
        assertEquals(403, status(auditor, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType",
                "RAW_MATERIAL", "itemId", rawMaterialId, "quantity", 1, "reason", "Auditor attempt")));
        assertEquals(403, status(auditor, HttpMethod.POST, "/api/costing/backfill", null));
    }

    @Test
    void reportsAreNotOpenToProductionOrSalesStaff() {
        assertEquals(403, status(token(RoleCode.PRODUCTION), HttpMethod.GET, "/api/reports/sales-register", null));
        assertEquals(403, status(token(RoleCode.SALESMAN), HttpMethod.GET, "/api/reports/sales-register", null));
        assertEquals(403, status(token(RoleCode.PRODUCTION), HttpMethod.GET, "/api/audit-logs", null));
        assertEquals(403, status(token(RoleCode.OWNER), HttpMethod.GET, "/api/audit-logs", null));
    }

    // ----- Helpers -------------------------------------------------------------

    private JsonNode trail(String entityType, long id) {
        return expect(call(token(RoleCode.AUDITOR), HttpMethod.GET,
                "/api/audit-logs/trail?entityType=" + entityType + "&entityId=" + id, null), 200);
    }

    private static JsonNode action(JsonNode trail, String action) {
        for (JsonNode entry : trail) {
            if (action.equals(entry.get("action").asText())) {
                return entry;
            }
        }
        throw new AssertionError("no " + action + " in the trail");
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        return body(result);
    }

    private String admin() {
        return token(RoleCode.ADMIN);
    }

    /**
     * A BOM for the fixture product: one raw material line and one packaging line, activated. A BOM must have both kinds.
     * Packaging stock is added here so the run can consume it.
     */
    private long bomFor(long product, long rawMaterial, String quantity, String batchOutput) {
        long packaging = newPackaging();
        expect(call(admin(), HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "PACKAGING_MATERIAL",
                "itemId", packaging, "quantity", new BigDecimal("100"), "reason", "Packaging for run test")), 201);
        long bom = expect(call(admin(), HttpMethod.POST, "/api/boms", Map.of("productId", product,
                "batchOutputQuantity", new BigDecimal(batchOutput), "items", List.of(
                        Map.of("itemType", "RAW_MATERIAL", "itemId", rawMaterial, "quantity", new BigDecimal(quantity),
                                "wastagePercent", BigDecimal.ZERO),
                        Map.of("itemType", "PACKAGING_MATERIAL", "itemId", packaging, "quantity", new BigDecimal("1"),
                                "wastagePercent", BigDecimal.ZERO)))), 201).get("id").asLong();
        expect(call(admin(), HttpMethod.POST, "/api/boms/" + bom + "/activate", null), 200);
        return bom;
    }

    private long newPackaging() {
        Map<String, Object> body = new HashMap<>(materialBody());
        body.put("unitId", units.findByCode("NOS").orElseThrow().getId());
        return expect(call(admin(), HttpMethod.POST, "/api/packaging-materials", body), 201).get("id").asLong();
    }

    /** The actual issue of every run line: the given quantity for the raw material, the planned quantity for the rest. */
    private List<Map<String, Object>> actualsFor(long run, String rawActual) {
        List<Map<String, Object>> lines = new java.util.ArrayList<>();
        for (JsonNode line : expect(call(admin(), HttpMethod.GET, "/api/production-runs/" + run, null), 200)
                .get("lines")) {
            boolean raw = "RAW_MATERIAL".equals(line.get("itemType").asText())
                    && line.get("itemId").asLong() == rawMaterialId;
            BigDecimal issued = raw ? new BigDecimal(rawActual) : line.get("plannedQuantity").decimalValue();
            lines.add(Map.of("lineId", line.get("id").asLong(), "actualIssued", issued,
                    "damagedQuantity", BigDecimal.ZERO));
        }
        return lines;
    }
}
