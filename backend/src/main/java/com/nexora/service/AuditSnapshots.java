package com.nexora.service;

import com.nexora.entity.CreditNote;
import com.nexora.entity.Invoice;
import com.nexora.entity.Payment;
import com.nexora.entity.ProductionRun;
import com.nexora.entity.ProductionRunLine;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Field snapshots for the audit trail. Each method returns the fields that describe a record's state, so a change can
 * be shown as before and after values. Call it before a change for the previous state, and after for the new state.
 */
final class AuditSnapshots {

    private AuditSnapshots() {
    }

    static Map<String, Object> invoice(Invoice invoice) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("invoiceNo", invoice.getInvoiceNo());
        values.put("status", String.valueOf(invoice.getStatus()));
        values.put("invoiceDate", String.valueOf(invoice.getInvoiceDate()));
        values.put("dueDate", String.valueOf(invoice.getDueDate()));
        values.put("customerId", invoice.getCustomer() == null ? null : invoice.getCustomer().getId());
        values.put("supplyType", String.valueOf(invoice.getSupplyType()));
        values.put("taxableTotal", invoice.getTaxableTotal());
        values.put("cgstTotal", invoice.getCgstTotal());
        values.put("sgstTotal", invoice.getSgstTotal());
        values.put("igstTotal", invoice.getIgstTotal());
        values.put("grandTotal", invoice.getGrandTotal());
        values.put("cancelReason", invoice.getCancelReason());
        return values;
    }

    static Map<String, Object> creditNote(CreditNote note) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("creditNoteNo", note.getCreditNoteNo());
        values.put("invoiceNo", note.getInvoice().getInvoiceNo());
        values.put("creditNoteDate", String.valueOf(note.getCreditNoteDate()));
        values.put("reason", note.getReason());
        values.put("taxableTotal", note.getTaxableTotal());
        values.put("cgstTotal", note.getCgstTotal());
        values.put("sgstTotal", note.getSgstTotal());
        values.put("igstTotal", note.getIgstTotal());
        values.put("grandTotal", note.getGrandTotal());
        return values;
    }

    static Map<String, Object> payment(Payment payment) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("paymentNo", payment.getPaymentNo());
        values.put("status", String.valueOf(payment.getStatus()));
        values.put("customerId", payment.getCustomer() == null ? null : payment.getCustomer().getId());
        values.put("amount", payment.getAmount());
        values.put("paymentDate", String.valueOf(payment.getPaymentDate()));
        values.put("mode", String.valueOf(payment.getMode()));
        values.put("referenceNo", payment.getReferenceNo());
        values.put("voidReason", payment.getVoidReason());
        return values;
    }

    /** Run header: status, planned and actual quantities, overheads and the stored cost snapshot. */
    static Map<String, Object> productionRun(ProductionRun run) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("runNo", run.getRunNo());
        values.put("status", String.valueOf(run.getStatus()));
        values.put("bomVersion", run.getBomVersion());
        values.put("batchCount", run.getBatchCount());
        values.put("expectedOutput", run.getExpectedOutput());
        values.put("producedQuantity", run.getProducedQuantity());
        values.put("labourExpense", run.getLabourExpense());
        values.put("gasPowerExpense", run.getGasPowerExpense());
        values.put("electricityExpense", run.getElectricityExpense());
        values.put("otherOverheadExpense", run.getOtherOverheadExpense());
        values.put("flagged", run.isFlagged());
        values.put("totalRunCost", run.getTotalRunCost());
        values.put("costPerPacket", run.getCostPerPacket());
        return values;
    }

    /** Actual quantities of every run line, for the run's completion record. */
    static List<Map<String, Object>> runLines(ProductionRun run) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (ProductionRunLine line : run.getLines()) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("lineId", line.getId());
            values.put("itemId", line.getRawMaterial() != null
                    ? line.getRawMaterial().getId() : line.getPackagingMaterial().getId());
            values.put("plannedQuantity", line.getPlannedQuantity());
            values.put("actualIssuedQuantity", line.getActualIssuedQuantity());
            values.put("damagedQuantity", line.getDamagedQuantity());
            lines.add(values);
        }
        return lines;
    }
}
