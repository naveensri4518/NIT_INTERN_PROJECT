-- NEXORA ERP: master data seed (NIT benchmark scenario).
--
-- Loads customers, suppliers, products, raw and packaging materials, price lists and BOMs.
-- The script is idempotent: every insert uses ON DUPLICATE KEY UPDATE id = id, so running it again changes nothing.
-- It is the only source of master records for the benchmark. Demo user accounts and opening stock are loaded by the
-- backend (SEED_BENCHMARK_DATA=true) because they need password hashing and the stock ledger.
--
-- Prerequisites: the schema must exist. Start the backend once so Flyway migrates the database, then run:
--   mysql --host=127.0.0.1 --port=3306 -u nexora_app -p nexora_erp < database/seed/master_data.sql
--
-- Units (KG, G, L, NOS, PKT) and product categories (MUR, MIX, CHP, SWT) come from Flyway migration V3.

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- Customers (GSTIN prefix = state code, state 33 = Tamil Nadu)
-- ---------------------------------------------------------------------------
INSERT INTO customers (code, name, customer_type, gstin, billing_address, state_name, state_code, city, phone, email, credit_limit, active)
VALUES
  ('CUS-001', 'Kaveri Supermarket', 'RETAILER', '33AABCK1234A1Z5', '12 Main Guard Street', 'Tamil Nadu', '33', 'Tiruchirappalli', '0431-400-1101', 'accounts@kaveri.example.com', 250000.00, TRUE),
  ('CUS-002', 'Lakshmi Traders', 'DISTRIBUTOR', '33AAFCL5521B1Z8', '45 Avinashi Road', 'Tamil Nadu', '33', 'Coimbatore', '0422-410-2208', 'accounts@lakshmi.example.com', 180000.00, TRUE),
  ('CUS-003', 'Velan Stores', 'RETAILER', '33AADCV7790C1Z2', '7 West Masi Street', 'Tamil Nadu', '33', 'Madurai', '0452-230-3314', 'velan@example.com', 120000.00, TRUE),
  ('CUS-004', 'Ganesh Kirana', 'RETAILER', '33AAGCG2381D1Z9', '22 Five Roads', 'Tamil Nadu', '33', 'Salem', '0427-240-4450', NULL, 90000.00, TRUE),
  ('CUS-005', 'Sri Meenakshi Mart', 'DISTRIBUTOR', '33AAHCS6614E1Z4', '101 East Veli Street', 'Tamil Nadu', '33', 'Madurai', '0452-260-5521', 'mart@example.com', 150000.00, TRUE),
  ('CUS-006', 'Thanjai Foods', 'DISTRIBUTOR', '33AAJCT9047F1Z1', '5 Grand Anicut Road', 'Tamil Nadu', '33', 'Thanjavur', '04362-270-6670', 'thanjai@example.com', 200000.00, TRUE)
ON DUPLICATE KEY UPDATE id = id;

-- ---------------------------------------------------------------------------
-- Suppliers
-- ---------------------------------------------------------------------------
INSERT INTO suppliers (code, name, gstin, address, state_name, state_code, city, contact_person, phone, email, active)
VALUES
  ('SUP-001', 'Sri Ganapathy Oil Mills', '33AABCS1234F1Z5', 'Oil Mill Road', 'Tamil Nadu', '33', 'Erode', 'R. Ganapathy', '0424-225-1100', NULL, TRUE),
  ('SUP-002', 'Madurai Flour Mills', '33AAFCM9012G1Z3', 'Flour Mill Compound, Thirunagar', 'Tamil Nadu', '33', 'Madurai', 'S. Muthu', '0452-231-7788', NULL, TRUE),
  ('SUP-003', 'Erode Packaging Co.', '33AADCE5678H1Z7', 'Industrial Estate, Perundurai Road', 'Tamil Nadu', '33', 'Erode', 'K. Arul', '0424-226-9090', 'sales@erodepack.example.com', TRUE),
  ('SUP-004', 'Sri Vinayaga Dairy', '33AAGCV3456J1Z0', 'Dairy Road', 'Tamil Nadu', '33', 'Salem', 'P. Vinayagam', '0427-244-6161', NULL, TRUE)
ON DUPLICATE KEY UPDATE id = id;

-- ---------------------------------------------------------------------------
-- Products (stock and sales unit PKT; pack_size is net grams per packet)
-- ---------------------------------------------------------------------------
INSERT INTO products (sku, name, category_id, unit_id, pack_size, hsn_code, gst_rate, selling_price, active)
SELECT 'MUR-THN-200', 'Murukku (Thenkuzhal) 200 g', c.id, u.id, 200.000, '2106', 5.00, 95.00, TRUE
FROM product_categories c, units_of_measure u WHERE c.code = 'MUR' AND u.code = 'PKT'
ON DUPLICATE KEY UPDATE sku = sku;

INSERT INTO products (sku, name, category_id, unit_id, pack_size, hsn_code, gst_rate, selling_price, active)
SELECT 'MUR-PLN-200', 'Murukku (Plain) 200 g', c.id, u.id, 200.000, '2106', 5.00, 90.00, TRUE
FROM product_categories c, units_of_measure u WHERE c.code = 'MUR' AND u.code = 'PKT'
ON DUPLICATE KEY UPDATE sku = sku;

INSERT INTO products (sku, name, category_id, unit_id, pack_size, hsn_code, gst_rate, selling_price, active)
SELECT 'MIX-CLS-250', 'Mixture (Classic) 250 g', c.id, u.id, 250.000, '2106', 5.00, 120.00, TRUE
FROM product_categories c, units_of_measure u WHERE c.code = 'MIX' AND u.code = 'PKT'
ON DUPLICATE KEY UPDATE sku = sku;

INSERT INTO products (sku, name, category_id, unit_id, pack_size, hsn_code, gst_rate, selling_price, active)
SELECT 'CHP-BAN-200', 'Banana Chips (Salted) 200 g', c.id, u.id, 200.000, '2106', 5.00, 110.00, TRUE
FROM product_categories c, units_of_measure u WHERE c.code = 'CHP' AND u.code = 'PKT'
ON DUPLICATE KEY UPDATE sku = sku;

INSERT INTO products (sku, name, category_id, unit_id, pack_size, hsn_code, gst_rate, selling_price, active)
SELECT 'CHP-POT-150', 'Potato Chips (Salted) 150 g', c.id, u.id, 150.000, '2106', 5.00, 85.00, TRUE
FROM product_categories c, units_of_measure u WHERE c.code = 'CHP' AND u.code = 'PKT'
ON DUPLICATE KEY UPDATE sku = sku;

INSERT INTO products (sku, name, category_id, unit_id, pack_size, hsn_code, gst_rate, selling_price, active)
SELECT 'SWT-MYS-250', 'Mysore Pak 250 g', c.id, u.id, 250.000, '1704', 18.00, 260.00, TRUE
FROM product_categories c, units_of_measure u WHERE c.code = 'SWT' AND u.code = 'PKT'
ON DUPLICATE KEY UPDATE sku = sku;

-- ---------------------------------------------------------------------------
-- Raw materials (SKU is stored in code). Valuation: FIFO, WEIGHTED_AVERAGE or STANDARD_COST.
-- ---------------------------------------------------------------------------
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-RICE-FLOUR', 'Rice flour', u.id, 150.000, 'WEIGHTED_AVERAGE', 62.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-URAD-FLOUR', 'Urad dal flour', u.id, 60.000, 'WEIGHTED_AVERAGE', 118.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-BESAN', 'Besan (gram flour)', u.id, 90.000, 'FIFO', 98.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-GROUNDNUT', 'Groundnut', u.id, 40.000, 'FIFO', 135.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-POTATO', 'Raw potato', u.id, 80.000, 'WEIGHTED_AVERAGE', 22.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-BANANA', 'Raw banana (nendran)', u.id, 60.000, 'WEIGHTED_AVERAGE', 28.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-SUGAR', 'Sugar', u.id, 120.000, 'WEIGHTED_AVERAGE', 44.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-GHEE', 'Ghee', u.id, 30.000, 'STANDARD_COST', 560.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-PALM-OIL', 'Refined palm oil', u.id, 500.000, 'FIFO', 124.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'L'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-SALT', 'Salt', u.id, 50.000, 'WEIGHTED_AVERAGE', 18.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO raw_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'RM-CHILLI', 'Red chilli powder', u.id, 40.000, 'WEIGHTED_AVERAGE', 240.0000, NULL, 0.00, TRUE FROM units_of_measure u WHERE u.code = 'KG'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;

-- ---------------------------------------------------------------------------
-- Packaging materials: pouches, carton and labels
-- ---------------------------------------------------------------------------
INSERT INTO packaging_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'PK-POUCH-150', 'Laminated pouch 150 g', u.id, 1000.000, 'WEIGHTED_AVERAGE', 3.5000, '48191000', 12.00, TRUE FROM units_of_measure u WHERE u.code = 'NOS'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO packaging_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'PK-POUCH-200', 'Laminated pouch 200 g', u.id, 1000.000, 'WEIGHTED_AVERAGE', 3.8000, '48191000', 12.00, TRUE FROM units_of_measure u WHERE u.code = 'NOS'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO packaging_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'PK-POUCH-250', 'Laminated pouch 250 g', u.id, 1000.000, 'WEIGHTED_AVERAGE', 4.1000, '48191000', 12.00, TRUE FROM units_of_measure u WHERE u.code = 'NOS'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO packaging_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'PK-CARTON-12', 'Corrugated carton (12 packets)', u.id, 200.000, 'STANDARD_COST', 28.0000, '48191000', 12.00, TRUE FROM units_of_measure u WHERE u.code = 'NOS'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;
INSERT INTO packaging_materials (code, name, unit_id, reorder_level, valuation_method, standard_cost, hsn_code, gst_rate, active)
SELECT 'PK-LABEL-200', 'Product label 200 g', u.id, 2000.000, 'FIFO', 1.2000, '48211090', 12.00, TRUE FROM units_of_measure u WHERE u.code = 'NOS'
ON DUPLICATE KEY UPDATE reorder_level = reorder_level;

-- ---------------------------------------------------------------------------
-- Price lists. Retail and distributor lists do not overlap, because they cover different customer types.
-- The distributor list is 8% below retail.
-- ---------------------------------------------------------------------------
INSERT INTO price_lists (code, name, customer_type, effective_from, effective_to, active, notes)
VALUES ('PL-RETAIL-2026', 'Retail price list 2026-27', 'RETAILER', '2026-04-01', NULL, TRUE, 'Standard retail prices, inclusive of pack.')
ON DUPLICATE KEY UPDATE id = id;
INSERT INTO price_lists (code, name, customer_type, effective_from, effective_to, active, notes)
VALUES ('PL-DIST-2026', 'Distributor price list 2026-27', 'DISTRIBUTOR', '2026-04-01', NULL, TRUE, 'Distributor prices, 8% below retail.')
ON DUPLICATE KEY UPDATE id = id;

INSERT INTO price_list_items (price_list_id, product_id, unit_price)
SELECT pl.id, p.id, x.price FROM price_lists pl
JOIN (SELECT 'MUR-THN-200' AS sku, 95.00 AS price UNION ALL SELECT 'MUR-PLN-200', 90.00 UNION ALL
      SELECT 'MIX-CLS-250', 120.00 UNION ALL SELECT 'CHP-BAN-200', 110.00 UNION ALL
      SELECT 'CHP-POT-150', 85.00 UNION ALL SELECT 'SWT-MYS-250', 260.00) x
JOIN products p ON p.sku = x.sku
WHERE pl.code = 'PL-RETAIL-2026'
ON DUPLICATE KEY UPDATE unit_price = unit_price;

INSERT INTO price_list_items (price_list_id, product_id, unit_price)
SELECT pl.id, p.id, x.price FROM price_lists pl
JOIN (SELECT 'MUR-THN-200' AS sku, 87.40 AS price UNION ALL SELECT 'MUR-PLN-200', 82.80 UNION ALL
      SELECT 'MIX-CLS-250', 110.40 UNION ALL SELECT 'CHP-BAN-200', 101.20 UNION ALL
      SELECT 'CHP-POT-150', 78.20 UNION ALL SELECT 'SWT-MYS-250', 239.20) x
JOIN products p ON p.sku = x.sku
WHERE pl.code = 'PL-DIST-2026'
ON DUPLICATE KEY UPDATE unit_price = unit_price;

-- ---------------------------------------------------------------------------
-- Bills of materials. Quantities are per batch. Version 1 of each product.
-- Banana chips is a draft. The others are active.
-- ---------------------------------------------------------------------------
INSERT INTO boms (product_id, version, status, batch_output_quantity, effective_from, notes)
SELECT p.id, 1, 'ACTIVE', 400.000, '2026-11-01', 'Benchmark batch recipe' FROM products p WHERE p.sku = 'MUR-THN-200'
ON DUPLICATE KEY UPDATE version = version;
INSERT INTO boms (product_id, version, status, batch_output_quantity, effective_from, notes)
SELECT p.id, 1, 'ACTIVE', 400.000, '2026-11-01', 'Benchmark batch recipe' FROM products p WHERE p.sku = 'MIX-CLS-250'
ON DUPLICATE KEY UPDATE version = version;
INSERT INTO boms (product_id, version, status, batch_output_quantity, effective_from, notes)
SELECT p.id, 1, 'ACTIVE', 500.000, '2026-11-01', 'Benchmark batch recipe' FROM products p WHERE p.sku = 'CHP-POT-150'
ON DUPLICATE KEY UPDATE version = version;
INSERT INTO boms (product_id, version, status, batch_output_quantity, effective_from, notes)
SELECT p.id, 1, 'DRAFT', 300.000, '2026-11-01', 'Benchmark batch recipe (draft, not yet approved)' FROM products p WHERE p.sku = 'CHP-BAN-200'
ON DUPLICATE KEY UPDATE version = version;
INSERT INTO boms (product_id, version, status, batch_output_quantity, effective_from, notes)
SELECT p.id, 1, 'ACTIVE', 200.000, '2026-11-01', 'Benchmark batch recipe' FROM products p WHERE p.sku = 'SWT-MYS-250'
ON DUPLICATE KEY UPDATE version = version;

-- Murukku (Thenkuzhal)
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, rm.id, NULL, x.qty, rm.unit_id, x.waste FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'MUR-THN-200' AND b.version = 1
JOIN (SELECT 'RM-RICE-FLOUR' AS code, 30.000 AS qty, 2.00 AS waste UNION ALL SELECT 'RM-URAD-FLOUR', 8.000, 2.00 UNION ALL
      SELECT 'RM-SALT', 0.600, 0.00 UNION ALL SELECT 'RM-PALM-OIL', 14.000, 5.00) x
JOIN raw_materials rm ON rm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.raw_material_id = rm.id);
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, NULL, pm.id, x.qty, pm.unit_id, 0.00 FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'MUR-THN-200' AND b.version = 1
JOIN (SELECT 'PK-POUCH-200' AS code, 400.000 AS qty UNION ALL SELECT 'PK-CARTON-12', 34.000) x
JOIN packaging_materials pm ON pm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.packaging_material_id = pm.id);

-- Mixture (Classic)
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, rm.id, NULL, x.qty, rm.unit_id, x.waste FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'MIX-CLS-250' AND b.version = 1
JOIN (SELECT 'RM-BESAN' AS code, 25.000 AS qty, 2.00 AS waste UNION ALL SELECT 'RM-GROUNDNUT', 20.000, 3.00 UNION ALL
      SELECT 'RM-PALM-OIL', 12.000, 5.00 UNION ALL SELECT 'RM-SALT', 0.800, 0.00 UNION ALL SELECT 'RM-CHILLI', 0.600, 0.00) x
JOIN raw_materials rm ON rm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.raw_material_id = rm.id);
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, NULL, pm.id, x.qty, pm.unit_id, 0.00 FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'MIX-CLS-250' AND b.version = 1
JOIN (SELECT 'PK-POUCH-250' AS code, 400.000 AS qty UNION ALL SELECT 'PK-CARTON-12', 34.000) x
JOIN packaging_materials pm ON pm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.packaging_material_id = pm.id);

-- Potato chips (Salted)
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, rm.id, NULL, x.qty, rm.unit_id, x.waste FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'CHP-POT-150' AND b.version = 1
JOIN (SELECT 'RM-POTATO' AS code, 60.000 AS qty, 4.00 AS waste UNION ALL SELECT 'RM-PALM-OIL', 15.000, 5.00 UNION ALL
      SELECT 'RM-SALT', 1.200, 0.00) x
JOIN raw_materials rm ON rm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.raw_material_id = rm.id);
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, NULL, pm.id, x.qty, pm.unit_id, 0.00 FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'CHP-POT-150' AND b.version = 1
JOIN (SELECT 'PK-POUCH-150' AS code, 500.000 AS qty UNION ALL SELECT 'PK-CARTON-12', 42.000) x
JOIN packaging_materials pm ON pm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.packaging_material_id = pm.id);

-- Banana chips (draft)
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, rm.id, NULL, x.qty, rm.unit_id, x.waste FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'CHP-BAN-200' AND b.version = 1
JOIN (SELECT 'RM-BANANA' AS code, 40.000 AS qty, 4.00 AS waste UNION ALL SELECT 'RM-PALM-OIL', 12.000, 5.00 UNION ALL
      SELECT 'RM-SALT', 0.600, 0.00) x
JOIN raw_materials rm ON rm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.raw_material_id = rm.id);
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, NULL, pm.id, x.qty, pm.unit_id, 0.00 FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'CHP-BAN-200' AND b.version = 1
JOIN (SELECT 'PK-POUCH-200' AS code, 300.000 AS qty UNION ALL SELECT 'PK-CARTON-12', 25.000) x
JOIN packaging_materials pm ON pm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.packaging_material_id = pm.id);

-- Mysore pak
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, rm.id, NULL, x.qty, rm.unit_id, x.waste FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'SWT-MYS-250' AND b.version = 1
JOIN (SELECT 'RM-SUGAR' AS code, 40.000 AS qty, 1.00 AS waste UNION ALL SELECT 'RM-GHEE', 12.000, 2.00 UNION ALL
      SELECT 'RM-BESAN', 20.000, 2.00) x
JOIN raw_materials rm ON rm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.raw_material_id = rm.id);
INSERT INTO bom_items (bom_id, raw_material_id, packaging_material_id, quantity, unit_id, wastage_percent)
SELECT b.id, NULL, pm.id, x.qty, pm.unit_id, 0.00 FROM boms b JOIN products p ON p.id = b.product_id AND p.sku = 'SWT-MYS-250' AND b.version = 1
JOIN (SELECT 'PK-POUCH-250' AS code, 200.000 AS qty UNION ALL SELECT 'PK-CARTON-12', 17.000) x
JOIN packaging_materials pm ON pm.code = x.code
WHERE NOT EXISTS (SELECT 1 FROM bom_items bi WHERE bi.bom_id = b.id AND bi.packaging_material_id = pm.id);
