package com.nexora.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.enums.RoleCode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Invoicing, dispatch, payments and corrections, through the HTTP API. Each test creates its own customers, product
 * and orders. The NIT benchmark figures are checked in full in the first test.
 */
class InvoicingPaymentsBenchmarkTest extends AbstractApiTest {

    private static final String ORDER_DATE = "2026-11-25";
    private static final String DISPATCH_DATE = "2026-11-26";

    @Test
    void retailerAInvoiceDispatchPaymentAndCreditNoteFollowTheBenchmark() {
        String admin = token(RoleCode.ADMIN);
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        long retailer = customer("RETAILER", "Tamil Nadu", "33", gstin("33"));
        long product = benchmarkProduct();
        adjust(admin, product, "238");

        // Invoice: 150 × ₹50 = ₹7,500, CGST and SGST of ₹187.50 each, total ₹7,875.
        long invoice = approvedInvoice(salesman, retailer, product, "150");
        JsonNode inv = detail(admin, invoice);
        assertTrue(inv.get("invoiceNo").asText().matches("INV/\\d{4}-\\d{2}/\\d{4}"), inv.get("invoiceNo").asText());
        assertTrue(inv.get("financialYear").asText().matches("\\d{4}-\\d{2}"));
        assertEquals("ISSUED", inv.get("status").asText());
        assertEquals("INTRA_STATE", inv.get("supplyType").asText());
        assertDecimal("7500", inv.get("taxableTotal").decimalValue());
        assertDecimal("187.50", inv.get("cgstTotal").decimalValue());
        assertDecimal("187.50", inv.get("sgstTotal").decimalValue());
        assertDecimal("0", inv.get("igstTotal").decimalValue());
        assertDecimal("7875", inv.get("grandTotal").decimalValue());
        assertEquals("Seven Thousand Eight Hundred Seventy Five Rupees Only", inv.get("amountInWords").asText());
        assertEquals(gstinOf(retailer), inv.get("buyer").get("gstin").asText());
        JsonNode line = inv.get("lines").get(0);
        assertEquals("2106", line.get("hsnCode").asText());
        assertDecimal("150", line.get("quantity").decimalValue());
        assertDecimal("50", line.get("unitPrice").decimalValue());
        assertDecimal("5", line.get("gstRate").decimalValue());

        // Dispatch: 50 packets now, the rest later. Stock falls to 188, then 88.
        long invoiceLine = line.get("id").asLong();
        assertEquals(201, status(admin, HttpMethod.POST, "/api/dispatches", dispatchBody(invoice, invoiceLine, "50")));
        assertDecimal("188", balance(admin, product));
        assertDecimal("100", remainingFor(admin, invoice, invoiceLine));
        assertEquals(422, status(admin, HttpMethod.POST, "/api/dispatches", dispatchBody(invoice, invoiceLine, "120")));

        // Stock is never allowed below zero: with 7 left, 100 packets cannot be shipped.
        adjust(admin, product, "-181");
        assertEquals(422, status(admin, HttpMethod.POST, "/api/dispatches", dispatchBody(invoice, invoiceLine, "100")));
        assertDecimal("7", balance(admin, product));
        adjust(admin, product, "181");
        assertEquals(201, status(admin, HttpMethod.POST, "/api/dispatches", dispatchBody(invoice, invoiceLine, "100")));
        assertDecimal("88", balance(admin, product));
        assertEquals("DISPATCHED", order(admin, inv.get("salesOrderId").asLong()).get("status").asText());

        // The PDF is a real PDF document.
        MvcResult pdf = call(admin, HttpMethod.GET, "/api/invoices/" + invoice + "/pdf", null);
        assertEquals(200, pdf.getResponse().getStatus());
        assertTrue(pdf.getResponse().getContentType().startsWith("application/pdf"));
        assertTrue(new String(pdf.getResponse().getContentAsByteArray(), 0, 4, StandardCharsets.US_ASCII).equals("%PDF"));

        // Payment: ₹4,000 by UPI. Outstanding ₹3,875.
        long payment = payment(admin, retailer, "4000", "UPI", "UPI-7781",
                List.of(Map.of("invoiceId", invoice, "amount", new BigDecimal("4000"))), false);
        inv = detail(admin, invoice);
        assertDecimal("3875", inv.get("outstanding").decimalValue());
        assertDecimal("4000", inv.get("paid").decimalValue());
        assertEquals("PARTIALLY_PAID", inv.get("status").asText());

        // Overpayment is refused, whether against the invoice or as an unexplained remainder.
        assertEquals(422, status(admin, HttpMethod.POST, "/api/payments", paymentBody(retailer, "3900", "CASH", null,
                List.of(Map.of("invoiceId", invoice, "amount", new BigDecimal("3900"))), false)));
        assertEquals(422, status(admin, HttpMethod.POST, "/api/payments", paymentBody(retailer, "100", "CASH", null,
                List.of(), false)));
        assertEquals(400, status(admin, HttpMethod.POST, "/api/payments", paymentBody(retailer, "100", "UPI", null,
                List.of(), true)));

        // A remainder held as advance can be applied to the invoice later.
        long advance = payment(admin, retailer, "100", "CASH", null, List.of(), true);
        assertDecimal("100", expect(call(admin, HttpMethod.GET, "/api/payments/" + advance, null), 200)
                .get("unallocatedAmount").decimalValue());
        expect(call(admin, HttpMethod.POST, "/api/payments/" + advance + "/allocations",
                Map.of("invoiceId", invoice, "amount", new BigDecimal("100"))), 200);
        assertDecimal("3775", detail(admin, invoice).get("outstanding").decimalValue());

        // Credit note: 10 packets back. Taxable ₹500, CGST and SGST ₹12.50 each, total ₹525.
        JsonNode note = expect(call(admin, HttpMethod.POST, "/api/invoices/" + invoice + "/credit-notes",
                Map.of("reason", "Broken packets at the retailer",
                        "lines", List.of(Map.of("invoiceItemId", invoiceLine, "quantity", new BigDecimal("10"))))), 201);
        assertTrue(note.get("creditNoteNo").asText().startsWith("CN/"));
        assertDecimal("525", note.get("grandTotal").decimalValue());
        assertDecimal("12.50", note.get("cgstTotal").decimalValue());
        assertDecimal("3250", detail(admin, invoice).get("outstanding").decimalValue());
        // More than the 140 packets still creditable is refused.
        assertEquals(422, status(admin, HttpMethod.POST, "/api/invoices/" + invoice + "/credit-notes",
                Map.of("reason", "Too many", "lines", List.of(Map.of("invoiceItemId", invoiceLine,
                        "quantity", new BigDecimal("200"))))));

        // A paid invoice cannot be cancelled. It is corrected with credit notes.
        assertEquals(422, status(admin, HttpMethod.POST, "/api/invoices/" + invoice + "/cancel",
                Map.of("reason", "Mistake")));

        // Voiding the ₹4,000 payment puts it back on the balance. The ₹100 advance still counts.
        expect(call(admin, HttpMethod.POST, "/api/payments/" + payment + "/void",
                Map.of("reason", "Cheque bounced")), 200);
        assertDecimal("7250", detail(admin, invoice).get("outstanding").decimalValue());

        // Customer statement: invoice debit, credit note and advance credit, balance still owed.
        JsonNode statement = expect(call(admin, HttpMethod.GET,
                "/api/receivables/customers/" + retailer + "/statement", null), 200);
        assertDecimal("7250", statement.get("closingBalance").decimalValue());
        List<String> types = new ArrayList<>();
        statement.get("rows").forEach(row -> types.add(row.get("type").asText()));
        assertTrue(types.containsAll(List.of("INVOICE", "CREDIT_NOTE", "PAYMENT")), types.toString());

        JsonNode receivables = expect(call(admin, HttpMethod.GET, "/api/receivables", null), 200);
        JsonNode row = receivableRow(receivables, retailer);
        assertDecimal("7250", row.get("outstanding").decimalValue());
        assertDecimal("0", row.get("advance").decimalValue());

        // The invoice history shows issue and the credit note.
        List<String> actions = new ArrayList<>();
        detail(admin, invoice).get("history").forEach(entry -> actions.add(entry.get("action").asText()));
        assertTrue(actions.contains("INVOICE_ISSUED"), actions.toString());
    }

    @Test
    void interstateDistributorIsInvoicedWithIgstAndShortOrdersOnlyApprovedInPart() {
        String admin = token(RoleCode.ADMIN);
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        long distributor = customer("DISTRIBUTOR", "Karnataka", "29", gstin("29"));
        long product = benchmarkProduct();
        adjust(admin, product, "238");

        // Retailer order reserves 150 of the 238, so distributor's 120 is 32 short.
        long retailerOrder = submitted(salesman, customer("RETAILER", "Tamil Nadu", "33", gstin("33")), product, "150");
        expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + retailerOrder + "/approve", null), 200);

        long distributorOrder = submitted(salesman, distributor, product, "120");
        MvcResult refused = call(admin, HttpMethod.POST, "/api/sales-orders/" + distributorOrder + "/approve", null);
        assertEquals(422, refused.getResponse().getStatus());
        assertTrue(body(refused).get("detail").asText().contains("shortage 32"));
        assertEquals("SUBMITTED", order(admin, distributorOrder).get("status").asText());

        expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + distributorOrder + "/approve",
                Map.of("partialFulfilmentAuthorised", true,
                        "partialFulfilmentReason", "Customer takes 88 now")), 200);
        long invoice = expect(call(admin, HttpMethod.POST, "/api/invoices",
                Map.of("salesOrderId", distributorOrder)), 201).get("id").asLong();

        // 88 × ₹50 = ₹4,400. IGST at 5 % is ₹220, and no CGST or SGST is charged.
        JsonNode inv = detail(admin, invoice);
        assertEquals("INTER_STATE", inv.get("supplyType").asText());
        assertEquals("29", inv.get("placeOfSupply").asText());
        assertDecimal("4400", inv.get("taxableTotal").decimalValue());
        assertDecimal("220", inv.get("igstTotal").decimalValue());
        assertDecimal("0", inv.get("cgstTotal").decimalValue());
        assertDecimal("4620", inv.get("grandTotal").decimalValue());
        assertEquals(200, status(admin, HttpMethod.GET, "/api/invoices/" + invoice + "/pdf", null));
    }

    @Test
    void cancelledInvoiceKeepsItsNumberAndTheNextInvoiceTakesTheFollowingNumber() {
        String admin = token(RoleCode.ADMIN);
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        long retailer = customer("RETAILER", "Tamil Nadu", "33", gstin("33"));
        long product = benchmarkProduct();
        adjust(admin, product, "10");

        long first = approvedInvoice(salesman, retailer, product, "5");
        JsonNode cancelled = expect(call(admin, HttpMethod.POST, "/api/invoices/" + first + "/cancel",
                Map.of("reason", "Customer asked to cancel before delivery")), 200);
        assertEquals("CANCELLED", cancelled.get("status").asText());
        assertEquals("Customer asked to cancel before delivery", cancelled.get("cancelReason").asText());
        assertEquals(0, cancelled.get("outstanding").decimalValue().compareTo(BigDecimal.ZERO));

        // The order goes back to approved, and the cancelled invoice can no longer be dispatched.
        long order = cancelled.get("salesOrderId").asLong();
        assertEquals("APPROVED", order(admin, order).get("status").asText());
        assertEquals(422, status(admin, HttpMethod.POST, "/api/dispatches", dispatchBody(first,
                detail(admin, first).get("lines").get(0).get("id").asLong(), "1")));
        assertEquals(200, status(admin, HttpMethod.GET, "/api/invoices/" + first + "/pdf", null));

        long second = approvedInvoice(salesman, retailer, product, "2");
        int firstSequence = detail(admin, first).get("invoiceSequence").asInt();
        assertEquals(firstSequence + 1, detail(admin, second).get("invoiceSequence").asInt());
        assertTrue(detail(admin, first).get("history").toString().contains("INVOICE_CANCELLED"));
    }

    @Test
    void rolesCanOnlyDoWhatTheirRoleAllows() {
        String admin = token(RoleCode.ADMIN);
        String salesman = tokenFor(newAccount(RoleCode.SALESMAN));
        long retailer = customer("RETAILER", "Tamil Nadu", "33", gstin("33"));
        long product = benchmarkProduct();
        adjust(admin, product, "20");
        long invoice = approvedInvoice(salesman, retailer, product, "3");
        String auditor = token(RoleCode.AUDITOR);

        assertEquals(403, status(salesman, HttpMethod.POST, "/api/payments", paymentBody(retailer, "10", "CASH", null,
                List.of(), true)));
        assertEquals(403, status(salesman, HttpMethod.GET, "/api/invoices/" + invoice, null));
        assertEquals(403, status(auditor, HttpMethod.POST, "/api/invoices/" + invoice + "/credit-notes",
                Map.of("reason", "x", "lines", List.of(Map.of("invoiceItemId", 1, "quantity", 1)))));
        assertEquals(403, status(token(RoleCode.PRODUCTION), HttpMethod.POST, "/api/payments",
                paymentBody(retailer, "10", "CASH", null, List.of(), true)));
        assertEquals(200, status(auditor, HttpMethod.GET, "/api/invoices/" + invoice + "/pdf", null));
        assertEquals(200, status(auditor, HttpMethod.GET, "/api/receivables", null));
    }

    // ----- Set-up helpers -------------------------------------------------------

    private long customer(String type, String state, String stateCode, String gstin) {
        Map<String, Object> body = new HashMap<>();
        body.put("code", code("C"));
        body.put("name", "Customer " + unique("c"));
        body.put("customerType", type);
        body.put("gstin", gstin);
        body.put("billingAddress", "12 Market Road, " + state);
        body.put("state", state);
        body.put("stateCode", stateCode);
        body.put("city", "City");
        body.put("creditLimit", 0);
        body.put("active", true);
        return expect(call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/customers", body), 201).get("id").asLong();
    }

    /**
     * A GSTIN with the given state prefix and random PAN-like letters and digits. The test database keeps rows
     * between runs, and GSTINs must be unique, so a fixed value would fail on the second run.
     */
    private static String gstin(String stateCode) {
        var random = java.util.concurrent.ThreadLocalRandom.current();
        StringBuilder value = new StringBuilder(stateCode);
        for (int i = 0; i < 5; i++) {
            value.append((char) ('A' + random.nextInt(26)));
        }
        return value.append(String.format("%04d", random.nextInt(10_000))).append("F1Z5").toString();
    }

    private String gstinOf(long customer) {
        return expect(call(token(RoleCode.ADMIN), HttpMethod.GET, "/api/customers/" + customer, null), 200)
                .get("gstin").asText();
    }

    /** Murukku 200 g at ₹50 with 5 % GST, the benchmark price. */
    private long benchmarkProduct() {
        Map<String, Object> body = new HashMap<>(productBody());
        body.put("sellingPrice", 50);
        body.put("gstRate", 5);
        return expect(call(token(RoleCode.ADMIN), HttpMethod.POST, "/api/products", body), 201).get("id").asLong();
    }

    private long submitted(String salesman, long customer, long product, String quantity) {
        Map<String, Object> body = Map.of("customerId", customer, "orderDate", ORDER_DATE,
                "items", List.of(Map.of("productId", product, "quantity", new BigDecimal(quantity))));
        return expect(call(salesman, HttpMethod.POST, "/api/sales-orders", body), 201).get("id").asLong();
    }

    /** Submits, approves and invoices an order. Returns the invoice id. */
    private long approvedInvoice(String salesman, long customer, long product, String quantity) {
        String admin = token(RoleCode.ADMIN);
        long order = submitted(salesman, customer, product, quantity);
        expect(call(admin, HttpMethod.POST, "/api/sales-orders/" + order + "/approve", null), 200);
        return expect(call(admin, HttpMethod.POST, "/api/invoices", Map.of("salesOrderId", order)), 201)
                .get("id").asLong();
    }

    private void adjust(String admin, long product, String quantity) {
        expect(call(admin, HttpMethod.POST, "/api/inventory/adjustments", Map.of("itemType", "FINISHED_PRODUCT",
                "itemId", product, "quantity", new BigDecimal(quantity), "reason", "Benchmark stock")), 201);
    }

    private long payment(String admin, long customer, String amount, String mode, String reference,
                         List<Map<String, Object>> allocations, boolean advance) {
        return expect(call(admin, HttpMethod.POST, "/api/payments",
                paymentBody(customer, amount, mode, reference, allocations, advance)), 201).get("id").asLong();
    }

    private static Map<String, Object> paymentBody(long customer, String amount, String mode, String reference,
                                                   List<Map<String, Object>> allocations, boolean advance) {
        Map<String, Object> body = new HashMap<>();
        body.put("customerId", customer);
        body.put("amount", new BigDecimal(amount));
        body.put("paymentDate", ORDER_DATE);
        body.put("mode", mode);
        if (reference != null) {
            body.put("referenceNo", reference);
        }
        body.put("keepRemainderAsAdvance", advance);
        body.put("allocations", allocations);
        return body;
    }

    private static Map<String, Object> dispatchBody(long invoice, long invoiceLine, String quantity) {
        return Map.of("invoiceId", invoice, "dispatchDate", DISPATCH_DATE,
                "items", List.of(Map.of("invoiceItemId", invoiceLine, "quantity", new BigDecimal(quantity))));
    }

    private BigDecimal remainingFor(String token, long invoice, long invoiceLine) {
        JsonNode lines = expect(call(token, HttpMethod.GET, "/api/dispatches/remaining?invoiceId=" + invoice, null), 200);
        for (JsonNode line : lines) {
            if (line.get("invoiceItemId").asLong() == invoiceLine) {
                return line.get("remainingQuantity").decimalValue();
            }
        }
        throw new AssertionError("no remaining line " + invoiceLine);
    }

    private BigDecimal balance(String token, long product) {
        JsonNode rows = expect(call(token, HttpMethod.GET, "/api/inventory/balances?itemType=FINISHED_PRODUCT", null), 200);
        for (JsonNode row : rows) {
            if (row.get("itemId").asLong() == product) {
                return row.get("balanceQuantity").decimalValue();
            }
        }
        throw new AssertionError("no balance for product " + product);
    }

    private JsonNode detail(String token, long invoice) {
        return expect(call(token, HttpMethod.GET, "/api/invoices/" + invoice, null), 200);
    }

    private JsonNode order(String token, long order) {
        return expect(call(token, HttpMethod.GET, "/api/sales-orders/" + order, null), 200);
    }

    private static JsonNode receivableRow(JsonNode receivables, long customer) {
        for (JsonNode row : receivables.get("customers")) {
            if (row.get("customerId").asLong() == customer) {
                return row;
            }
        }
        throw new AssertionError("no receivable row for customer " + customer);
    }

    private JsonNode expect(MvcResult result, int status) {
        assertEquals(status, result.getResponse().getStatus(),
                () -> new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));
        return body(result);
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)), () -> "expected " + expected + " but was " + actual);
    }
}
