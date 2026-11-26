-- V9: GST invoicing, credit notes, dispatch against invoices, and payments with allocations.
--
-- 1. Document numbers come from per-financial-year sequences. Existing invoices keep their numbers, and their
--    sequence values are back-filled so the new numbers continue without a collision.
-- 2. Invoices keep the seller, buyer and place-of-supply details they were issued with.
-- 3. Corrections use credit notes. Posted invoices and credit notes are never deleted.
-- 4. A payment can be split across invoices (payment_allocations). A payment can also be voided, which keeps its row.
-- 5. Dispatch lines can point at invoice lines, so dispatches are recorded against invoices.

-- ---------------------------------------------------------------------------
-- Numbering
-- ---------------------------------------------------------------------------

CREATE TABLE document_sequences (
    document_type  VARCHAR(20) NOT NULL,
    financial_year VARCHAR(9)  NOT NULL,
    last_number    INT         NOT NULL,
    updated_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (document_type, financial_year),
    CONSTRAINT ck_document_sequences_type CHECK (document_type IN ('INVOICE', 'CREDIT_NOTE', 'PAYMENT')),
    CONSTRAINT ck_document_sequences_last CHECK (last_number >= 0)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Invoices
-- ---------------------------------------------------------------------------

ALTER TABLE invoices
    ADD COLUMN financial_year VARCHAR(9) NULL AFTER invoice_no,
    ADD COLUMN invoice_sequence INT NULL AFTER financial_year,
    ADD COLUMN seller_name VARCHAR(150) NULL,
    ADD COLUMN seller_gstin VARCHAR(15) NULL,
    ADD COLUMN seller_address VARCHAR(255) NULL,
    ADD COLUMN seller_state_code VARCHAR(2) NULL,
    ADD COLUMN seller_state_name VARCHAR(60) NULL,
    ADD COLUMN buyer_name VARCHAR(150) NULL,
    ADD COLUMN buyer_billing_address VARCHAR(255) NULL,
    ADD COLUMN buyer_state_name VARCHAR(60) NULL,
    ADD COLUMN place_of_supply_name VARCHAR(60) NULL,
    ADD COLUMN supply_type VARCHAR(12) NULL,
    ADD COLUMN cancel_reason VARCHAR(255) NULL,
    ADD COLUMN cancelled_at DATETIME(6) NULL,
    ADD COLUMN cancelled_by BIGINT NULL;

-- Financial year: April to March. An invoice dated 2026-11-25 belongs to 2026-27.
UPDATE invoices
SET financial_year = CASE
    WHEN MONTH(invoice_date) >= 4 THEN CONCAT(YEAR(invoice_date), '-', RIGHT(YEAR(invoice_date) + 1, 2))
    ELSE CONCAT(YEAR(invoice_date) - 1, '-', RIGHT(YEAR(invoice_date), 2))
END;

UPDATE invoices i
JOIN (SELECT id, ROW_NUMBER() OVER (PARTITION BY financial_year ORDER BY id) AS rn FROM invoices) t ON t.id = i.id
SET i.invoice_sequence = t.rn;

-- Buyer snapshot from the customer master as it stands now. Seller details are not known for old invoices.
UPDATE invoices i
JOIN customers c ON c.id = i.customer_id
SET i.buyer_name = c.name,
    i.buyer_billing_address = c.billing_address,
    i.buyer_state_name = c.state_name,
    i.place_of_supply_name = c.state_name,
    i.supply_type = IF(i.place_of_supply = '33', 'INTRA_STATE', 'INTER_STATE');

-- Invoices cancelled before cancellation reasons existed get a placeholder reason so the check constraint holds.
UPDATE invoices
SET cancel_reason = 'Cancelled before cancellation reasons were recorded'
WHERE status = 'CANCELLED' AND cancel_reason IS NULL;

ALTER TABLE invoices MODIFY financial_year VARCHAR(9) NOT NULL;
ALTER TABLE invoices MODIFY invoice_sequence INT NOT NULL;
ALTER TABLE invoices ADD CONSTRAINT uk_invoices_fy_sequence UNIQUE (financial_year, invoice_sequence);
ALTER TABLE invoices ADD CONSTRAINT ck_invoices_supply_type CHECK (
    supply_type IS NULL OR supply_type IN ('INTRA_STATE', 'INTER_STATE'));
ALTER TABLE invoices ADD CONSTRAINT ck_invoices_cancel_reason CHECK (
    status <> 'CANCELLED' OR cancel_reason IS NOT NULL);
ALTER TABLE invoices ADD CONSTRAINT fk_invoices_cancelled_by FOREIGN KEY (cancelled_by) REFERENCES users (id);

INSERT INTO document_sequences (document_type, financial_year, last_number)
SELECT 'INVOICE', financial_year, MAX(invoice_sequence) FROM invoices GROUP BY financial_year;

ALTER TABLE invoice_items
    ADD COLUMN product_name VARCHAR(150) NULL AFTER product_id,
    ADD COLUMN unit_code VARCHAR(10) NULL AFTER product_name;

UPDATE invoice_items ii
JOIN products p ON p.id = ii.product_id
JOIN units_of_measure u ON u.id = p.unit_id
SET ii.product_name = p.name, ii.unit_code = u.code;

-- ---------------------------------------------------------------------------
-- Credit notes
-- ---------------------------------------------------------------------------

CREATE TABLE credit_notes (
    id                   BIGINT        NOT NULL AUTO_INCREMENT,
    credit_note_no       VARCHAR(30)   NOT NULL,
    financial_year       VARCHAR(9)    NOT NULL,
    credit_note_sequence INT           NOT NULL,
    invoice_id           BIGINT        NOT NULL,
    customer_id          BIGINT        NOT NULL,
    credit_note_date     DATE          NOT NULL,
    reason               VARCHAR(255)  NOT NULL,
    taxable_total        DECIMAL(15,2) NOT NULL,
    cgst_total           DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    sgst_total           DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    igst_total           DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    grand_total          DECIMAL(15,2) NOT NULL,
    issued_by            BIGINT        NOT NULL,
    created_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_credit_notes_no UNIQUE (credit_note_no),
    CONSTRAINT uk_credit_notes_sequence UNIQUE (financial_year, credit_note_sequence),
    CONSTRAINT fk_credit_notes_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id),
    CONSTRAINT fk_credit_notes_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_credit_notes_issued_by FOREIGN KEY (issued_by) REFERENCES users (id),
    CONSTRAINT ck_credit_notes_total CHECK (grand_total = ROUND(taxable_total + cgst_total + sgst_total + igst_total, 2)),
    CONSTRAINT ck_credit_notes_positive CHECK (grand_total > 0),
    KEY ix_credit_notes_invoice (invoice_id)
) ENGINE = InnoDB;

CREATE TABLE credit_note_items (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    credit_note_id  BIGINT        NOT NULL,
    invoice_item_id BIGINT        NOT NULL,
    product_id      BIGINT        NOT NULL,
    product_name    VARCHAR(150)  NOT NULL,
    hsn_code        VARCHAR(8)    NOT NULL,
    quantity        DECIMAL(15,3) NOT NULL,
    unit_price      DECIMAL(15,2) NOT NULL,
    gst_rate        DECIMAL(5,2)  NOT NULL,
    taxable_amount  DECIMAL(15,2) NOT NULL,
    cgst_amount     DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    sgst_amount     DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    igst_amount     DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    line_total      DECIMAL(15,2) NOT NULL,
    created_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_credit_note_items_note FOREIGN KEY (credit_note_id) REFERENCES credit_notes (id) ON DELETE CASCADE,
    CONSTRAINT fk_credit_note_items_invoice_item FOREIGN KEY (invoice_item_id) REFERENCES invoice_items (id),
    CONSTRAINT fk_credit_note_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_credit_note_items_quantity CHECK (quantity > 0),
    KEY ix_credit_note_items_invoice_item (invoice_item_id)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Payments and allocations
-- ---------------------------------------------------------------------------

ALTER TABLE payments
    ADD COLUMN customer_id BIGINT NULL AFTER payment_no,
    ADD COLUMN status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE' AFTER reference_no,
    ADD COLUMN remarks VARCHAR(255) NULL,
    ADD COLUMN void_reason VARCHAR(255) NULL,
    ADD COLUMN voided_by BIGINT NULL,
    ADD COLUMN voided_at DATETIME(6) NULL;

UPDATE payments p JOIN invoices i ON i.id = p.invoice_id SET p.customer_id = i.customer_id;

ALTER TABLE payments MODIFY customer_id BIGINT NOT NULL;
ALTER TABLE payments ADD CONSTRAINT fk_payments_customer FOREIGN KEY (customer_id) REFERENCES customers (id);
ALTER TABLE payments ADD CONSTRAINT fk_payments_voided_by FOREIGN KEY (voided_by) REFERENCES users (id);
ALTER TABLE payments ADD CONSTRAINT ck_payments_status CHECK (status IN ('ACTIVE', 'VOIDED'));
ALTER TABLE payments ADD CONSTRAINT ck_payments_void_reason CHECK (status = 'ACTIVE' OR void_reason IS NOT NULL);
ALTER TABLE payments ADD CONSTRAINT ck_payments_reference CHECK (mode = 'CASH' OR reference_no IS NOT NULL);

CREATE TABLE payment_allocations (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    payment_id   BIGINT        NOT NULL,
    invoice_id   BIGINT        NOT NULL,
    amount       DECIMAL(15,2) NOT NULL,
    allocated_by BIGINT        NOT NULL,
    allocated_at DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_payment_allocations_payment FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT fk_payment_allocations_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id),
    CONSTRAINT fk_payment_allocations_user FOREIGN KEY (allocated_by) REFERENCES users (id),
    CONSTRAINT ck_payment_allocations_amount CHECK (amount > 0),
    KEY ix_payment_allocations_invoice (invoice_id),
    KEY ix_payment_allocations_payment (payment_id)
) ENGINE = InnoDB;

-- Existing payments were one-invoice payments. Each becomes one allocation.
INSERT INTO payment_allocations (payment_id, invoice_id, amount, allocated_by, allocated_at)
SELECT id, invoice_id, amount, received_by, created_at FROM payments;

ALTER TABLE payments DROP FOREIGN KEY fk_payments_invoice;
ALTER TABLE payments DROP COLUMN invoice_id;

-- ---------------------------------------------------------------------------
-- Dispatch lines against invoice lines
-- ---------------------------------------------------------------------------

ALTER TABLE dispatch_items
    ADD COLUMN invoice_item_id BIGINT NULL AFTER dispatch_id,
    ADD CONSTRAINT fk_dispatch_items_invoice_item FOREIGN KEY (invoice_item_id) REFERENCES invoice_items (id);
