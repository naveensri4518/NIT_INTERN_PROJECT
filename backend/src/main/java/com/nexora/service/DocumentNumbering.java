package com.nexora.service;

import com.nexora.enums.DocumentType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sequential document numbers per type and financial year, for example INV/2026-27/0001.
 *
 * <p>The counter row is locked while the next value is read and written. The number is used in the same transaction
 * that creates the document. If that transaction rolls back, the counter rolls back too, so the sequence has no gaps
 * and no number is used twice.
 *
 * <p>The first number of a financial year needs a counter row. That row is created in its own short transaction, and
 * committed before the caller locks it. Creating it inside the caller's transaction made concurrent first issues
 * deadlock on the gap in the index, because each transaction held a gap lock and then waited for the other's insert.
 */
@Service
public class DocumentNumbering {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate ownTransaction;

    public DocumentNumbering(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.ownTransaction = new TransactionTemplate(transactions);
        this.ownTransaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Next number in the sequence. Must run inside the transaction that creates the document. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int next(DocumentType type, String financialYear) {
        ensureCounter(type, financialYear);
        Integer last = jdbc.queryForObject(
                "SELECT last_number FROM document_sequences WHERE document_type = ? AND financial_year = ? FOR UPDATE",
                Integer.class, type.name(), financialYear);
        int next = (last == null ? 0 : last) + 1;
        jdbc.update("UPDATE document_sequences SET last_number = ? WHERE document_type = ? AND financial_year = ?",
                next, type.name(), financialYear);
        return next;
    }

    /** Creates the counter row if it does not exist, in a transaction of its own that commits straight away. */
    private void ensureCounter(DocumentType type, String financialYear) {
        ownTransaction.executeWithoutResult(status -> jdbc.update(
                "INSERT IGNORE INTO document_sequences (document_type, financial_year, last_number) VALUES (?, ?, 0)",
                type.name(), financialYear));
    }

    /** Formats a document number, for example INV/2026-27/0001. */
    public static String format(DocumentType type, String financialYear, int sequence) {
        return type.prefix() + "/" + financialYear + "/" + String.format("%04d", sequence);
    }
}
