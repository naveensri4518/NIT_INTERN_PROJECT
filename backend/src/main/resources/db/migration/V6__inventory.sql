-- V6: inventory management.
--
-- 1. Units get a base factor for mass (base G), volume (base ML) and count (base PCS). Packets and cartons have no
--    global factor because their size depends on the item. Those conversions live in item_unit_conversions.
-- 2. Stock movement types are renamed to the names used by the inventory specification. Existing ledger rows are
--    relabelled. The append-only triggers are dropped only for that relabel and are recreated at the end of this file.
--    No quantity or balance changes.
-- 3. Purchase receipts and production consumption store their source line and unit cost on the movement.

-- ---------------------------------------------------------------------------
-- Units and item-specific conversions
-- ---------------------------------------------------------------------------

ALTER TABLE units_of_measure
    ADD COLUMN base_factor DECIMAL(18,6) NULL AFTER unit_type;

INSERT INTO units_of_measure (code, name, unit_type, base_factor) VALUES
    ('PCS', 'Piece',  'COUNT', 1),
    ('CTN', 'Carton', 'COUNT', NULL);

UPDATE units_of_measure
SET base_factor = CASE code
    WHEN 'G'   THEN 1
    WHEN 'KG'  THEN 1000
    WHEN 'ML'  THEN 1
    WHEN 'L'   THEN 1000
    WHEN 'NOS' THEN 1
    ELSE base_factor
END
WHERE code IN ('G', 'KG', 'ML', 'L', 'NOS');

CREATE TABLE item_unit_conversions (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    item_type    VARCHAR(20)   NOT NULL,
    item_id      BIGINT        NOT NULL,
    from_unit_id BIGINT        NOT NULL,
    to_unit_id   BIGINT        NOT NULL,
    factor       DECIMAL(18,6) NOT NULL,
    created_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_item_unit_conversions UNIQUE (item_type, item_id, from_unit_id, to_unit_id),
    CONSTRAINT fk_item_unit_conversions_from FOREIGN KEY (from_unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT fk_item_unit_conversions_to FOREIGN KEY (to_unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT ck_item_unit_conversions_type CHECK (item_type IN ('RAW_MATERIAL', 'PACKAGING_MATERIAL', 'FINISHED_PRODUCT')),
    CONSTRAINT ck_item_unit_conversions_units CHECK (from_unit_id <> to_unit_id),
    CONSTRAINT ck_item_unit_conversions_factor CHECK (factor > 0),
    KEY ix_item_unit_conversions_item (item_type, item_id)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Stock ledger: new columns, new movement names
-- ---------------------------------------------------------------------------

ALTER TABLE stock_movements
    ADD COLUMN source_line_id BIGINT NULL AFTER source_id,
    ADD COLUMN unit_cost DECIMAL(15,4) NULL AFTER remarks;

DROP TRIGGER trg_stock_movements_no_update;
DROP TRIGGER trg_stock_movements_no_delete;

ALTER TABLE stock_movements DROP CHECK ck_stock_movements_type;
ALTER TABLE stock_movements DROP CHECK ck_stock_movements_source;

UPDATE stock_movements SET source_type = 'SALES_RETURN' WHERE movement_type = 'DISPATCH_RETURN';

UPDATE stock_movements
SET movement_type = CASE movement_type
    WHEN 'OPENING_BALANCE'        THEN 'OPENING_STOCK'
    WHEN 'PRODUCTION_CONSUMPTION' THEN 'PRODUCTION_ISSUE'
    WHEN 'WASTAGE'                THEN 'PRODUCTION_WASTAGE'
    WHEN 'DISPATCH_RETURN'        THEN 'SALES_RETURN'
    WHEN 'ADJUSTMENT'             THEN 'STOCK_ADJUSTMENT'
    ELSE movement_type
END;

ALTER TABLE stock_movements ADD CONSTRAINT ck_stock_movements_type CHECK (movement_type IN (
    'OPENING_STOCK', 'PURCHASE_RECEIPT', 'PRODUCTION_ISSUE', 'PRODUCTION_OUTPUT',
    'PRODUCTION_WASTAGE', 'SALES_DISPATCH', 'SALES_RETURN', 'STOCK_ADJUSTMENT'));

ALTER TABLE stock_movements ADD CONSTRAINT ck_stock_movements_source CHECK (source_type IN (
    'OPENING', 'PURCHASE', 'PRODUCTION_RUN', 'DISPATCH', 'SALES_RETURN', 'ADJUSTMENT'));

CREATE TRIGGER trg_stock_movements_no_update
BEFORE UPDATE ON stock_movements
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'stock_movements is append-only: updates are not allowed';

CREATE TRIGGER trg_stock_movements_no_delete
BEFORE DELETE ON stock_movements
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'stock_movements is append-only: deletes are not allowed';
