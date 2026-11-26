package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.DocumentType;
import com.nexora.enums.RoleCode;
import com.nexora.service.DocumentNumbering;
import java.util.Random;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Concurrency and database invariants. Parallel requests must not repeat invoice numbers or post a production run
 * twice. The invariants below must hold for every row in the database, not just for the rows this test creates, so
 * they also catch data written by earlier code.
 */
class ConcurrencyAndIntegrityTest extends AbstractApiTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DocumentNumbering documentNumbering;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void parallelInvoiceIssueNeverRepeatsOrSkipsANumber() throws Exception {
        String admin = token(RoleCode.ADMIN);
        List<Long> orders = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            orders.add(createApprovedOrder());
        }
        ExecutorService pool = Executors.newFixedThreadPool(orders.size());
        try {
            List<Future<MvcResult>> results = new ArrayList<>();
            for (long order : orders) {
                results.add(pool.submit((Callable<MvcResult>) () ->
                        call(admin, HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order))));
            }
            Set<String> numbers = new HashSet<>();
            List<Long> sequences = new ArrayList<>();
            for (Future<MvcResult> future : results) {
                MvcResult result = future.get();
                assertEquals(201, result.getResponse().getStatus(), () -> "issue failed: "
                        + new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8));
                String number = body(result).get("invoiceNo").asText();
                assertTrue(numbers.add(number), "invoice number " + number + " was issued twice");
                sequences.add(Long.parseLong(number.substring(number.lastIndexOf('/') + 1)));
            }
            long min = sequences.stream().mapToLong(Long::longValue).min().orElseThrow();
            long max = sequences.stream().mapToLong(Long::longValue).max().orElseThrow();
            assertEquals(orders.size(), max - min + 1, "no gaps in the sequence for concurrent issues");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void parallelCompletionOfOneRunPostsStockOnce() throws Exception {
        String admin = token(RoleCode.ADMIN);
        long bom = bomFor();
        long run = expect(call(admin, HttpMethod.POST, "/api/production-runs", Map.of("bomId", bom,
                "batchCount", new BigDecimal("1"), "runDate", "2026-11-25", "supervisorName", "Parallel")), 201)
                .get("id").asLong();
        JsonNode planned = expect(call(admin, HttpMethod.GET, "/api/production-runs/" + run, null), 200);
        List<Map<String, Object>> lines = new ArrayList<>();
        planned.get("lines").forEach(line -> lines.add(Map.of("lineId", line.get("id").asLong(),
                "actualIssued", line.get("plannedQuantity").decimalValue(), "damagedQuantity", BigDecimal.ZERO)));
        Map<String, Object> body = Map.of("goodOutput", new BigDecimal("8"), "labourExpense", BigDecimal.ZERO,
                "gasPowerExpense", BigDecimal.ZERO, "lines", lines);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> first = pool.submit(() -> call(admin, HttpMethod.POST,
                    "/api/production-runs/" + run + "/complete", body));
            Future<MvcResult> second = pool.submit(() -> call(admin, HttpMethod.POST,
                    "/api/production-runs/" + run + "/complete", body));
            List<Integer> statuses = List.of(first.get().getResponse().getStatus(), second.get().getResponse().getStatus());
            assertEquals(1, statuses.stream().filter(s -> s == 200).count(), "exactly one completion succeeds: " + statuses);
            assertEquals(1, statuses.stream().filter(s -> s == 422).count(), "the other is refused: " + statuses);
        } finally {
            pool.shutdownNow();
        }

        Integer outputs = jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movements
                WHERE source_type = 'PRODUCTION_RUN' AND source_id = ? AND movement_type = 'PRODUCTION_OUTPUT'
                """, Integer.class, run);
        assertEquals(1, outputs.intValue(), "the good output is posted once");
    }

    /**
     * The first number of a new financial year: no counter row exists yet, and eight transactions ask at once. Each
     * must get a distinct number, with no deadlock and no gap.
     */
    @Test
    void firstNumberOfAFinancialYearIsSafeUnderConcurrency() throws Exception {
        String year = (1500 + new java.util.Random().nextInt(400)) + "-" + "01";
        jdbc.update("DELETE FROM document_sequences WHERE document_type = 'INVOICE' AND financial_year = ?", year);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Integer>> numbers = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                numbers.add(pool.submit(() -> new TransactionTemplate(transactionManager)
                        .execute(status -> documentNumbering.next(DocumentType.INVOICE, year))));
            }
            Set<Integer> distinct = new HashSet<>();
            for (Future<Integer> future : numbers) {
                assertTrue(distinct.add(future.get()), "a number was handed out twice");
            }
            assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7, 8), distinct, "numbers 1 to 8, with no gap");
        } finally {
            pool.shutdownNow();
            jdbc.update("DELETE FROM document_sequences WHERE document_type = 'INVOICE' AND financial_year = ?", year);
        }
    }

    /**
     * Invariants over every row. Each query counts violations, so each must be zero.
     */
    @Test
    void databaseInvariantsHold() {
        assertZero("stock balances are never negative", """
                SELECT COUNT(*) FROM (SELECT raw_material_id AS k, SUM(quantity) AS s FROM stock_movements
                  WHERE raw_material_id IS NOT NULL GROUP BY raw_material_id HAVING s < 0
                  UNION ALL
                  SELECT packaging_material_id, SUM(quantity) FROM stock_movements
                  WHERE packaging_material_id IS NOT NULL GROUP BY packaging_material_id HAVING SUM(quantity) < 0
                  UNION ALL
                  SELECT product_id, SUM(quantity) FROM stock_movements
                  WHERE product_id IS NOT NULL GROUP BY product_id HAVING SUM(quantity) < 0) v
                """);
        assertZero("invoice numbers are unique", """
                SELECT COUNT(*) FROM (SELECT invoice_no FROM invoices GROUP BY invoice_no HAVING COUNT(*) > 1) d
                """);
        assertZero("invoice totals add up: taxable plus tax equals the total", """
                SELECT COUNT(*) FROM invoices
                WHERE ABS(grand_total - (taxable_total + cgst_total + sgst_total + igst_total)) > 0.005
                """);
        assertZero("invoice lines add up to the invoice totals", """
                SELECT COUNT(*) FROM invoices i JOIN (
                  SELECT invoice_id, SUM(taxable_amount) AS t, SUM(line_total) AS g FROM invoice_items
                  GROUP BY invoice_id) l ON l.invoice_id = i.id
                WHERE ABS(l.t - i.taxable_total) > 0.005 OR ABS(l.g - i.grand_total) > 0.005
                """);
        assertZero("active payments never allocate more than they received", """
                SELECT COUNT(*) FROM payments p JOIN (SELECT payment_id, SUM(amount) AS s FROM payment_allocations
                  GROUP BY payment_id) a ON a.payment_id = p.id
                WHERE p.status = 'ACTIVE' AND a.s > p.amount + 0.005
                """);
        assertZero("no invoice is paid beyond its total", """
                SELECT COUNT(*) FROM invoices i JOIN (
                  SELECT pa.invoice_id, SUM(pa.amount) AS s FROM payment_allocations pa
                  JOIN payments p ON p.id = pa.payment_id WHERE p.status = 'ACTIVE' GROUP BY pa.invoice_id) a
                  ON a.invoice_id = i.id
                WHERE i.status <> 'CANCELLED' AND a.s > i.grand_total + 0.005
                """);
        assertZero("completed run output matches the ledger", """
                SELECT COUNT(*) FROM production_runs r WHERE r.status = 'COMPLETED' AND r.produced_quantity <>
                  COALESCE((SELECT SUM(m.quantity) FROM stock_movements m WHERE m.source_type = 'PRODUCTION_RUN'
                    AND m.source_id = r.id AND m.movement_type = 'PRODUCTION_OUTPUT'), 0)
                """);
        assertZero("completed run issues match the ledger, line by line", """
                SELECT COUNT(*) FROM production_run_lines l
                JOIN production_runs r ON r.id = l.production_run_id AND r.status = 'COMPLETED'
                LEFT JOIN (SELECT source_line_id, SUM(-quantity) AS s FROM stock_movements
                  WHERE source_type = 'PRODUCTION_RUN' AND movement_type IN ('PRODUCTION_ISSUE', 'PRODUCTION_WASTAGE')
                  GROUP BY source_line_id) m ON m.source_line_id = l.id
                WHERE ABS(COALESCE(m.s, 0) - COALESCE(l.actual_issued_quantity, 0)) > 0.0005
                """);
        assertZero("each stock document line is posted once", """
                SELECT COUNT(*) FROM (SELECT source_type, source_id, movement_type, source_line_id
                  FROM stock_movements WHERE source_line_id IS NOT NULL
                  GROUP BY source_type, source_id, movement_type, source_line_id HAVING COUNT(*) > 1) d
                """);
        assertZero("every completed sale order has a total that matches its lines", """
                SELECT COUNT(*) FROM sales_orders o JOIN (SELECT sales_order_id, SUM(line_total) AS g
                  FROM sales_order_items GROUP BY sales_order_id) l ON l.sales_order_id = o.id
                WHERE o.status <> 'DRAFT' AND ABS(l.g - o.grand_total) > 0.005
                """);
    }

    // ----- Helpers ---------------------------------------------------------------

    private void assertZero(String rule, String sql) {
        Integer violations = jdbc.queryForObject(sql, Integer.class);
        assertEquals(0, violations.intValue(), () -> "invariant broken: " + rule + " (" + violations + " rows)");
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        return body(result);
    }

    /** A BOM with a raw material and a packaging line, activated, with stock for one batch. */
    private long bomFor() {
        String admin = token(RoleCode.ADMIN);
        Map<String, Object> packagingBody = new java.util.HashMap<>(materialBody());
        packagingBody.put("unitId", units.findByCode("NOS").orElseThrow().getId());
        long packaging = expect(call(admin, HttpMethod.POST, "/api/packaging-materials", packagingBody), 201)
                .get("id").asLong();
        expect(call(admin, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "PACKAGING_MATERIAL",
                "itemId", packaging, "quantity", new BigDecimal("50"), "reason", "Stock for concurrency test")), 201);
        expect(call(admin, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "RAW_MATERIAL",
                "itemId", rawMaterialId, "quantity", new BigDecimal("50"), "reason", "Stock for concurrency test")), 201);
        long bom = expect(call(admin, HttpMethod.POST, "/api/boms", Map.of("productId", productId,
                "batchOutputQuantity", new BigDecimal("10"), "items", List.of(
                        Map.of("itemType", "RAW_MATERIAL", "itemId", rawMaterialId, "quantity", new BigDecimal("2"),
                                "wastagePercent", BigDecimal.ZERO),
                        Map.of("itemType", "PACKAGING_MATERIAL", "itemId", packaging, "quantity", new BigDecimal("1"),
                                "wastagePercent", BigDecimal.ZERO)))), 201).get("id").asLong();
        expect(call(admin, HttpMethod.POST, "/api/boms/" + bom + "/activate", null), 200);
        return bom;
    }
}
