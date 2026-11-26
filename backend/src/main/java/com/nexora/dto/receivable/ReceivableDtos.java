package com.nexora.dto.receivable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class ReceivableDtos {

    private ReceivableDtos() {
    }

    /**
     * One customer's position. invoiced and credited are for live invoices. paid is active payments applied to invoices.
     * outstanding = invoiced − credited − paid. advance is payments not yet applied to any invoice.
     */
    public record CustomerReceivable(
            Long customerId,
            String customerName,
            String stateName,
            long openInvoices,
            BigDecimal invoiced,
            BigDecimal credited,
            BigDecimal paid,
            BigDecimal outstanding,
            BigDecimal overdue,
            BigDecimal advance,
            LocalDate lastPaymentDate) {
    }

    public record ReceivablesSummary(
            BigDecimal totalOutstanding,
            BigDecimal totalOverdue,
            BigDecimal totalAdvance,
            List<CustomerReceivable> customers) {
    }

    /** One entry in a customer statement. debit increases what the customer owes, credit reduces it. */
    public record StatementRow(
            LocalDate date,
            String type,
            String reference,
            String description,
            BigDecimal debit,
            BigDecimal credit,
            BigDecimal balance) {
    }

    /** balance is positive when the customer owes money and negative when the customer has an advance. */
    public record CustomerStatement(
            Long customerId,
            String customerName,
            BigDecimal closingBalance,
            List<StatementRow> rows) {
    }
}