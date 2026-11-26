-- V8: sales order lifecycle.
--
-- Statuses are renamed to the names used by the order workflow:
--   DRAFT -> SUBMITTED, CONFIRMED -> APPROVED, CANCELLED -> REJECTED, and INVOICED is new.
-- An approved order that already has a live invoice becomes INVOICED.
-- Each order also gets an event history, approval and rejection fields, and a record of any partial fulfilment.

ALTER TABLE sales_orders DROP CHECK ck_sales_orders_status;

UPDATE sales_orders
SET status = CASE status
    WHEN 'DRAFT' THEN 'SUBMITTED'
    WHEN 'CONFIRMED' THEN 'APPROVED'
    WHEN 'CANCELLED' THEN 'REJECTED'
    ELSE status
END;

UPDATE sales_orders o
SET o.status = 'INVOICED'
WHERE o.status = 'APPROVED'
  AND EXISTS (SELECT 1 FROM invoices i WHERE i.sales_order_id = o.id AND i.status <> 'CANCELLED');

ALTER TABLE sales_orders ADD CONSTRAINT ck_sales_orders_status CHECK (status IN (
    'SUBMITTED', 'APPROVED', 'REJECTED', 'INVOICED', 'PARTIALLY_DISPATCHED', 'DISPATCHED'));

ALTER TABLE sales_orders ADD COLUMN submitted_at DATETIME(6) NULL AFTER order_date;
UPDATE sales_orders SET submitted_at = created_at;
ALTER TABLE sales_orders MODIFY submitted_at DATETIME(6) NOT NULL;

ALTER TABLE sales_orders ADD COLUMN approved_by BIGINT NULL AFTER created_by;
ALTER TABLE sales_orders ADD COLUMN approved_at DATETIME(6) NULL AFTER approved_by;
ALTER TABLE sales_orders ADD COLUMN rejection_reason VARCHAR(255) NULL AFTER approved_at;
ALTER TABLE sales_orders ADD COLUMN partial_fulfilment_authorised BOOLEAN NOT NULL DEFAULT FALSE AFTER rejection_reason;
ALTER TABLE sales_orders ADD COLUMN partial_fulfilment_reason VARCHAR(255) NULL AFTER partial_fulfilment_authorised;
ALTER TABLE sales_orders ADD COLUMN partial_authorised_by BIGINT NULL AFTER partial_fulfilment_reason;
ALTER TABLE sales_orders ADD CONSTRAINT fk_sales_orders_approved_by FOREIGN KEY (approved_by) REFERENCES users (id);
ALTER TABLE sales_orders ADD CONSTRAINT fk_sales_orders_partial_by FOREIGN KEY (partial_authorised_by) REFERENCES users (id);
ALTER TABLE sales_orders ADD CONSTRAINT ck_sales_orders_partial CHECK (
    NOT partial_fulfilment_authorised OR partial_fulfilment_reason IS NOT NULL);

-- Lines keep the quantity and price they were ordered at, once an administrator changes them.
ALTER TABLE sales_order_items ADD COLUMN original_quantity DECIMAL(15,3) NULL AFTER line_total;
ALTER TABLE sales_order_items ADD COLUMN original_unit_price DECIMAL(15,2) NULL AFTER original_quantity;

CREATE TABLE sales_order_events (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    sales_order_id BIGINT       NOT NULL,
    event_type     VARCHAR(40)  NOT NULL,
    actor_username VARCHAR(50)  NOT NULL,
    occurred_at    DATETIME(6)  NOT NULL,
    details        VARCHAR(500) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_sales_order_events_order FOREIGN KEY (sales_order_id) REFERENCES sales_orders (id) ON DELETE CASCADE,
    CONSTRAINT ck_sales_order_events_type CHECK (event_type IN (
        'SUBMITTED', 'EDITED', 'APPROVED', 'PARTIALLY_APPROVED', 'REJECTED',
        'INVOICED', 'INVOICE_CANCELLED', 'DISPATCHED', 'PARTIALLY_DISPATCHED')),
    KEY ix_sales_order_events_order (sales_order_id, occurred_at)
) ENGINE = InnoDB;

-- Orders that already exist get a SUBMITTED event, so their history starts from submission.
INSERT INTO sales_order_events (sales_order_id, event_type, actor_username, occurred_at, details)
SELECT o.id, 'SUBMITTED', u.username, o.created_at, CONCAT('Order ', o.order_no, ' (migrated)')
FROM sales_orders o
JOIN users u ON u.id = o.created_by;
