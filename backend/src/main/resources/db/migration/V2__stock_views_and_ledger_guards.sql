-- V2: stock balances are derived from the stock ledger, never stored.
-- Each view sums signed movement quantities per item. A reconciliation check is possible by comparing
-- these views against a fresh aggregation of stock_movements.

CREATE VIEW v_raw_material_balances AS
SELECT rm.id                         AS raw_material_id,
       rm.code                       AS code,
       rm.name                       AS name,
       u.code                        AS unit_code,
       COALESCE(SUM(sm.quantity), 0) AS balance_quantity
FROM raw_materials rm
JOIN units_of_measure u ON u.id = rm.unit_id
LEFT JOIN stock_movements sm ON sm.raw_material_id = rm.id
GROUP BY rm.id, rm.code, rm.name, u.code;

CREATE VIEW v_packaging_material_balances AS
SELECT pm.id                         AS packaging_material_id,
       pm.code                       AS code,
       pm.name                       AS name,
       u.code                        AS unit_code,
       COALESCE(SUM(sm.quantity), 0) AS balance_quantity
FROM packaging_materials pm
JOIN units_of_measure u ON u.id = pm.unit_id
LEFT JOIN stock_movements sm ON sm.packaging_material_id = pm.id
GROUP BY pm.id, pm.code, pm.name, u.code;

CREATE VIEW v_product_balances AS
SELECT p.id                         AS product_id,
       p.sku                        AS code,
       p.name                       AS name,
       u.code                       AS unit_code,
       COALESCE(SUM(sm.quantity), 0) AS balance_quantity
FROM products p
JOIN units_of_measure u ON u.id = p.unit_id
LEFT JOIN stock_movements sm ON sm.product_id = p.id
GROUP BY p.id, p.sku, p.name, u.code;

-- The ledger is append-only. Corrections are made with new reversing movements.
CREATE TRIGGER trg_stock_movements_no_update
BEFORE UPDATE ON stock_movements
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'stock_movements is append-only: updates are not allowed';

CREATE TRIGGER trg_stock_movements_no_delete
BEFORE DELETE ON stock_movements
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'stock_movements is append-only: deletes are not allowed';

-- The audit trail is immutable as well.
CREATE TRIGGER trg_audit_logs_no_update
BEFORE UPDATE ON audit_logs
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only: updates are not allowed';

CREATE TRIGGER trg_audit_logs_no_delete
BEFORE DELETE ON audit_logs
FOR EACH ROW
SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only: deletes are not allowed';
