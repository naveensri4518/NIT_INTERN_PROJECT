-- V1: core schema for NEXORA ERP (MySQL 8.0+, database nexora_erp)
--
-- Conventions
--  * BIGINT surrogate primary keys (AUTO_INCREMENT).
--  * DECIMAL for every quantity and money value. Rates use DECIMAL(15,4), amounts DECIMAL(15,2).
--  * DATETIME(6) timestamps stored in UTC.
--  * Controlled statuses are VARCHAR columns checked by CHECK constraints, mapped to Java enums.
--  * Stock is an append-only ledger (stock_movements). Balances are derived by views (V2).
--  * Historical documents keep snapshots (GSTIN, HSN, GST rate, unit price) so later master changes do not rewrite them.

-- ---------------------------------------------------------------------------
-- Security
-- ---------------------------------------------------------------------------

CREATE TABLE roles (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(30)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_roles_code UNIQUE (code),
    CONSTRAINT ck_roles_code CHECK (code IN ('SALESMAN', 'ADMIN', 'PRODUCTION', 'AUDITOR', 'OWNER'))
) ENGINE = InnoDB;

CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(50)  NOT NULL,
    email         VARCHAR(255) NOT NULL,
    full_name     VARCHAR(120) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at DATETIME(6)  NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE = InnoDB;

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id),
    KEY ix_user_roles_role (role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Reference masters
-- ---------------------------------------------------------------------------

CREATE TABLE units_of_measure (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    code       VARCHAR(10) NOT NULL,
    name       VARCHAR(50) NOT NULL,
    unit_type  VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_units_code UNIQUE (code),
    CONSTRAINT ck_units_type CHECK (unit_type IN ('MASS', 'VOLUME', 'COUNT'))
) ENGINE = InnoDB;

CREATE TABLE product_categories (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(20)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_product_categories_code UNIQUE (code),
    CONSTRAINT uk_product_categories_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE customers (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    code         VARCHAR(20)   NOT NULL,
    name         VARCHAR(150)  NOT NULL,
    gstin        VARCHAR(15)      NULL,
    state_code   VARCHAR(2)       NOT NULL,
    address      VARCHAR(255)  NULL,
    city         VARCHAR(100)  NULL,
    phone        VARCHAR(20)   NULL,
    email        VARCHAR(255)  NULL,
    credit_limit DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    active       BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_customers_code UNIQUE (code),
    CONSTRAINT uk_customers_gstin UNIQUE (gstin),
    CONSTRAINT ck_customers_credit CHECK (credit_limit >= 0),
    KEY ix_customers_name (name)
) ENGINE = InnoDB;

CREATE TABLE suppliers (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    code       VARCHAR(20)  NOT NULL,
    name       VARCHAR(150) NOT NULL,
    gstin      VARCHAR(15)     NULL,
    state_code VARCHAR(2)      NOT NULL,
    address    VARCHAR(255) NULL,
    city       VARCHAR(100) NULL,
    phone      VARCHAR(20)  NULL,
    email      VARCHAR(255) NULL,
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_suppliers_code UNIQUE (code),
    CONSTRAINT uk_suppliers_gstin UNIQUE (gstin),
    KEY ix_suppliers_name (name)
) ENGINE = InnoDB;

-- Finished goods sold to customers.
-- unit_id is the stock and sales unit (for example PKT). pack_size is the net weight of one unit in grams.
CREATE TABLE products (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    sku           VARCHAR(30)   NOT NULL,
    name          VARCHAR(150)  NOT NULL,
    category_id   BIGINT        NOT NULL,
    unit_id       BIGINT        NOT NULL,
    pack_size     DECIMAL(10,3) NOT NULL,
    hsn_code      VARCHAR(8)    NOT NULL,
    gst_rate      DECIMAL(5,2)  NOT NULL,
    selling_price DECIMAL(15,2) NOT NULL,
    active        BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_products_sku UNIQUE (sku),
    CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES product_categories (id),
    CONSTRAINT fk_products_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT ck_products_pack CHECK (pack_size > 0),
    CONSTRAINT ck_products_price CHECK (selling_price >= 0),
    CONSTRAINT ck_products_gst CHECK (gst_rate BETWEEN 0 AND 100)
) ENGINE = InnoDB;

CREATE TABLE raw_materials (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    code           VARCHAR(30)   NOT NULL,
    name           VARCHAR(150)  NOT NULL,
    unit_id        BIGINT        NOT NULL,
    reorder_level  DECIMAL(15,3) NOT NULL DEFAULT 0.000,
    standard_cost  DECIMAL(15,4) NOT NULL DEFAULT 0.0000,
    hsn_code       VARCHAR(8)    NULL,
    gst_rate       DECIMAL(5,2)  NOT NULL DEFAULT 0.00,
    active         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at     DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_raw_materials_code UNIQUE (code),
    CONSTRAINT uk_raw_materials_name UNIQUE (name),
    CONSTRAINT fk_raw_materials_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT ck_raw_materials_reorder CHECK (reorder_level >= 0),
    CONSTRAINT ck_raw_materials_cost CHECK (standard_cost >= 0),
    CONSTRAINT ck_raw_materials_gst CHECK (gst_rate BETWEEN 0 AND 100)
) ENGINE = InnoDB;

CREATE TABLE packaging_materials (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    code           VARCHAR(30)   NOT NULL,
    name           VARCHAR(150)  NOT NULL,
    unit_id        BIGINT        NOT NULL,
    reorder_level  DECIMAL(15,3) NOT NULL DEFAULT 0.000,
    standard_cost  DECIMAL(15,4) NOT NULL DEFAULT 0.0000,
    hsn_code       VARCHAR(8)    NULL,
    gst_rate       DECIMAL(5,2)  NOT NULL DEFAULT 0.00,
    active         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at     DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_packaging_materials_code UNIQUE (code),
    CONSTRAINT uk_packaging_materials_name UNIQUE (name),
    CONSTRAINT fk_packaging_materials_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT ck_packaging_reorder CHECK (reorder_level >= 0),
    CONSTRAINT ck_packaging_cost CHECK (standard_cost >= 0),
    CONSTRAINT ck_packaging_gst CHECK (gst_rate BETWEEN 0 AND 100)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Production planning
-- ---------------------------------------------------------------------------

-- One BOM per product and version. At most one ACTIVE BOM per product, enforced by the
-- generated column active_product_id, which is NULL for non-active BOMs (NULLs are not unique-checked).
CREATE TABLE boms (
    id                    BIGINT        NOT NULL AUTO_INCREMENT,
    product_id            BIGINT        NOT NULL,
    version               INT           NOT NULL,
    status                VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    batch_output_quantity DECIMAL(15,3) NOT NULL,
    effective_from        DATE          NULL,
    notes                 VARCHAR(500)  NULL,
    active_product_id     BIGINT GENERATED ALWAYS AS (CASE WHEN status = 'ACTIVE' THEN product_id ELSE NULL END) STORED,
    created_at            DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at            DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_boms_product_version UNIQUE (product_id, version),
    CONSTRAINT uk_boms_one_active_per_product UNIQUE (active_product_id),
    CONSTRAINT fk_boms_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_boms_status CHECK (status IN ('DRAFT', 'ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_boms_output CHECK (batch_output_quantity > 0),
    CONSTRAINT ck_boms_version CHECK (version >= 1)
) ENGINE = InnoDB;

-- A BOM line references exactly one material: a raw material or a packaging material.
CREATE TABLE bom_items (
    id                     BIGINT        NOT NULL AUTO_INCREMENT,
    bom_id                 BIGINT        NOT NULL,
    raw_material_id        BIGINT        NULL,
    packaging_material_id  BIGINT        NULL,
    quantity               DECIMAL(15,3) NOT NULL,
    unit_id                BIGINT        NOT NULL,
    wastage_percent        DECIMAL(5,2)  NOT NULL DEFAULT 0.00,
    created_at             DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at             DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_bom_items_bom FOREIGN KEY (bom_id) REFERENCES boms (id) ON DELETE CASCADE,
    CONSTRAINT fk_bom_items_raw FOREIGN KEY (raw_material_id) REFERENCES raw_materials (id),
    CONSTRAINT fk_bom_items_packaging FOREIGN KEY (packaging_material_id) REFERENCES packaging_materials (id),
    CONSTRAINT fk_bom_items_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT uk_bom_items_raw UNIQUE (bom_id, raw_material_id),
    CONSTRAINT uk_bom_items_packaging UNIQUE (bom_id, packaging_material_id),
    CONSTRAINT ck_bom_items_one_material CHECK ((raw_material_id IS NOT NULL) + (packaging_material_id IS NOT NULL) = 1),
    CONSTRAINT ck_bom_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_bom_items_wastage CHECK (wastage_percent BETWEEN 0 AND 100)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Purchasing
-- ---------------------------------------------------------------------------

CREATE TABLE purchases (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    purchase_no         VARCHAR(30)   NOT NULL,
    supplier_id         BIGINT        NOT NULL,
    supplier_invoice_no VARCHAR(50)   NOT NULL,
    purchase_date       DATE          NOT NULL,
    status              VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    taxable_total       DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    tax_total           DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    grand_total         DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    notes               VARCHAR(500)  NULL,
    created_by          BIGINT        NOT NULL,
    created_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_purchases_no UNIQUE (purchase_no),
    CONSTRAINT uk_purchases_supplier_invoice UNIQUE (supplier_id, supplier_invoice_no),
    CONSTRAINT fk_purchases_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
    CONSTRAINT fk_purchases_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_purchases_status CHECK (status IN ('DRAFT', 'RECEIVED', 'CANCELLED')),
    CONSTRAINT ck_purchases_totals CHECK (grand_total = ROUND(taxable_total + tax_total, 2)),
    KEY ix_purchases_date (purchase_date),
    KEY ix_purchases_status (status)
) ENGINE = InnoDB;

CREATE TABLE purchase_items (
    id                    BIGINT        NOT NULL AUTO_INCREMENT,
    purchase_id           BIGINT        NOT NULL,
    raw_material_id       BIGINT        NULL,
    packaging_material_id BIGINT        NULL,
    quantity              DECIMAL(15,3) NOT NULL,
    unit_id               BIGINT        NOT NULL,
    unit_price            DECIMAL(15,4) NOT NULL,
    gst_rate              DECIMAL(5,2)  NOT NULL DEFAULT 0.00,
    taxable_amount        DECIMAL(15,2) NOT NULL,
    tax_amount            DECIMAL(15,2) NOT NULL,
    line_total            DECIMAL(15,2) NOT NULL,
    created_at            DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at            DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_purchase_items_purchase FOREIGN KEY (purchase_id) REFERENCES purchases (id) ON DELETE CASCADE,
    CONSTRAINT fk_purchase_items_raw FOREIGN KEY (raw_material_id) REFERENCES raw_materials (id),
    CONSTRAINT fk_purchase_items_packaging FOREIGN KEY (packaging_material_id) REFERENCES packaging_materials (id),
    CONSTRAINT fk_purchase_items_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT ck_purchase_items_one_material CHECK ((raw_material_id IS NOT NULL) + (packaging_material_id IS NOT NULL) = 1),
    CONSTRAINT ck_purchase_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_purchase_items_price CHECK (unit_price >= 0),
    CONSTRAINT ck_purchase_items_gst CHECK (gst_rate BETWEEN 0 AND 100)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Production runs
-- ---------------------------------------------------------------------------

CREATE TABLE production_runs (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    run_no            VARCHAR(30)   NOT NULL,
    bom_id            BIGINT        NOT NULL,
    planned_quantity  DECIMAL(15,3) NOT NULL,
    produced_quantity DECIMAL(15,3) NOT NULL DEFAULT 0.000,
    wastage_quantity  DECIMAL(15,3) NOT NULL DEFAULT 0.000,
    run_date          DATE          NOT NULL,
    status            VARCHAR(20)   NOT NULL DEFAULT 'PLANNED',
    started_at        DATETIME(6)   NULL,
    completed_at      DATETIME(6)   NULL,
    created_by        BIGINT        NOT NULL,
    created_at        DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_production_runs_no UNIQUE (run_no),
    CONSTRAINT fk_production_runs_bom FOREIGN KEY (bom_id) REFERENCES boms (id),
    CONSTRAINT fk_production_runs_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_production_runs_status CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT ck_production_runs_planned CHECK (planned_quantity > 0),
    CONSTRAINT ck_production_runs_produced CHECK (produced_quantity >= 0),
    CONSTRAINT ck_production_runs_wastage CHECK (wastage_quantity >= 0),
    KEY ix_production_runs_bom (bom_id),
    KEY ix_production_runs_date (run_date),
    KEY ix_production_runs_status (status)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Stock ledger (append-only). Balances are derived in V2 views.
-- ---------------------------------------------------------------------------

CREATE TABLE stock_movements (
    id                    BIGINT        NOT NULL AUTO_INCREMENT,
    raw_material_id       BIGINT        NULL,
    packaging_material_id BIGINT        NULL,
    product_id            BIGINT        NULL,
    movement_type         VARCHAR(30)   NOT NULL,
    quantity              DECIMAL(15,3) NOT NULL,
    unit_id               BIGINT        NOT NULL,
    source_type           VARCHAR(30)   NOT NULL,
    source_document_no    VARCHAR(40)   NOT NULL,
    source_id             BIGINT        NULL,
    recorded_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    recorded_by           BIGINT        NOT NULL,
    remarks               VARCHAR(255)  NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_stock_movements_raw FOREIGN KEY (raw_material_id) REFERENCES raw_materials (id),
    CONSTRAINT fk_stock_movements_packaging FOREIGN KEY (packaging_material_id) REFERENCES packaging_materials (id),
    CONSTRAINT fk_stock_movements_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_stock_movements_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT fk_stock_movements_recorded_by FOREIGN KEY (recorded_by) REFERENCES users (id),
    CONSTRAINT ck_stock_movements_one_item CHECK (
        ((raw_material_id IS NOT NULL) + (packaging_material_id IS NOT NULL) + (product_id IS NOT NULL)) = 1
    ),
    CONSTRAINT ck_stock_movements_quantity CHECK (quantity <> 0),
    CONSTRAINT ck_stock_movements_type CHECK (movement_type IN (
        'OPENING_BALANCE', 'PURCHASE_RECEIPT', 'PRODUCTION_CONSUMPTION', 'PRODUCTION_OUTPUT',
        'WASTAGE', 'SALES_DISPATCH', 'DISPATCH_RETURN', 'ADJUSTMENT')),
    CONSTRAINT ck_stock_movements_source CHECK (source_type IN (
        'OPENING', 'PURCHASE', 'PRODUCTION_RUN', 'DISPATCH', 'ADJUSTMENT')),
    KEY ix_stock_movements_raw (raw_material_id, recorded_at),
    KEY ix_stock_movements_packaging (packaging_material_id, recorded_at),
    KEY ix_stock_movements_product (product_id, recorded_at),
    KEY ix_stock_movements_source (source_type, source_document_no),
    KEY ix_stock_movements_recorded_at (recorded_at)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Sales, invoicing and dispatch
-- ---------------------------------------------------------------------------

CREATE TABLE sales_orders (
    id                     BIGINT        NOT NULL AUTO_INCREMENT,
    order_no               VARCHAR(30)   NOT NULL,
    customer_id            BIGINT        NOT NULL,
    order_date             DATE          NOT NULL,
    expected_dispatch_date DATE          NULL,
    status                 VARCHAR(30)   NOT NULL DEFAULT 'DRAFT',
    taxable_total          DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    tax_total              DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    grand_total            DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    notes                  VARCHAR(500)  NULL,
    created_by             BIGINT        NOT NULL,
    created_at             DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at             DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_sales_orders_no UNIQUE (order_no),
    CONSTRAINT fk_sales_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_sales_orders_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_sales_orders_status CHECK (status IN (
        'DRAFT', 'CONFIRMED', 'PARTIALLY_DISPATCHED', 'DISPATCHED', 'CANCELLED')),
    KEY ix_sales_orders_customer (customer_id),
    KEY ix_sales_orders_status (status),
    KEY ix_sales_orders_date (order_date)
) ENGINE = InnoDB;

CREATE TABLE sales_order_items (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    sales_order_id  BIGINT        NOT NULL,
    product_id      BIGINT        NOT NULL,
    quantity        DECIMAL(15,3) NOT NULL,
    unit_price      DECIMAL(15,2) NOT NULL,
    gst_rate        DECIMAL(5,2)  NOT NULL,
    taxable_amount  DECIMAL(15,2) NOT NULL,
    tax_amount      DECIMAL(15,2) NOT NULL,
    line_total      DECIMAL(15,2) NOT NULL,
    created_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_sales_order_items_product UNIQUE (sales_order_id, product_id),
    CONSTRAINT fk_sales_order_items_order FOREIGN KEY (sales_order_id) REFERENCES sales_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_sales_order_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_sales_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_sales_order_items_price CHECK (unit_price >= 0),
    CONSTRAINT ck_sales_order_items_gst CHECK (gst_rate BETWEEN 0 AND 100)
) ENGINE = InnoDB;

CREATE TABLE invoices (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    invoice_no      VARCHAR(30)   NOT NULL,
    sales_order_id  BIGINT        NULL,
    customer_id     BIGINT        NOT NULL,
    invoice_date    DATE          NOT NULL,
    due_date        DATE          NOT NULL,
    customer_gstin  VARCHAR(15)      NULL,
    place_of_supply VARCHAR(2)       NOT NULL,
    taxable_total   DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    cgst_total      DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    sgst_total      DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    igst_total      DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    grand_total     DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    status          VARCHAR(20)   NOT NULL DEFAULT 'ISSUED',
    issued_by       BIGINT        NOT NULL,
    created_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_invoices_no UNIQUE (invoice_no),
    CONSTRAINT fk_invoices_order FOREIGN KEY (sales_order_id) REFERENCES sales_orders (id),
    CONSTRAINT fk_invoices_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_invoices_issued_by FOREIGN KEY (issued_by) REFERENCES users (id),
    CONSTRAINT ck_invoices_status CHECK (status IN ('ISSUED', 'PARTIALLY_PAID', 'PAID', 'CANCELLED')),
    CONSTRAINT ck_invoices_total CHECK (grand_total = ROUND(taxable_total + cgst_total + sgst_total + igst_total, 2)),
    CONSTRAINT ck_invoices_due CHECK (due_date >= invoice_date),
    KEY ix_invoices_customer (customer_id),
    KEY ix_invoices_date (invoice_date),
    KEY ix_invoices_status (status)
) ENGINE = InnoDB;

CREATE TABLE invoice_items (
    id                    BIGINT        NOT NULL AUTO_INCREMENT,
    invoice_id            BIGINT        NOT NULL,
    sales_order_item_id   BIGINT        NULL,
    product_id            BIGINT        NOT NULL,
    hsn_code              VARCHAR(8)    NOT NULL,
    quantity              DECIMAL(15,3) NOT NULL,
    unit_price            DECIMAL(15,2) NOT NULL,
    gst_rate              DECIMAL(5,2)  NOT NULL,
    taxable_amount        DECIMAL(15,2) NOT NULL,
    cgst_amount           DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    sgst_amount           DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    igst_amount           DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    line_total            DECIMAL(15,2) NOT NULL,
    created_at            DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at            DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_invoice_items_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id) ON DELETE CASCADE,
    CONSTRAINT fk_invoice_items_order_item FOREIGN KEY (sales_order_item_id) REFERENCES sales_order_items (id),
    CONSTRAINT fk_invoice_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_invoice_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_invoice_items_gst CHECK (gst_rate BETWEEN 0 AND 100)
) ENGINE = InnoDB;

CREATE TABLE dispatches (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    dispatch_no   VARCHAR(30)  NOT NULL,
    sales_order_id BIGINT      NOT NULL,
    invoice_id    BIGINT       NULL,
    dispatch_date DATE         NOT NULL,
    vehicle_no    VARCHAR(20)  NULL,
    transporter   VARCHAR(100) NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    dispatched_by BIGINT       NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_dispatches_no UNIQUE (dispatch_no),
    CONSTRAINT fk_dispatches_order FOREIGN KEY (sales_order_id) REFERENCES sales_orders (id),
    CONSTRAINT fk_dispatches_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id),
    CONSTRAINT fk_dispatches_dispatched_by FOREIGN KEY (dispatched_by) REFERENCES users (id),
    CONSTRAINT ck_dispatches_status CHECK (status IN ('PENDING', 'DISPATCHED', 'DELIVERED', 'CANCELLED')),
    KEY ix_dispatches_order (sales_order_id),
    KEY ix_dispatches_status (status)
) ENGINE = InnoDB;

CREATE TABLE dispatch_items (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    dispatch_id         BIGINT        NOT NULL,
    sales_order_item_id BIGINT        NOT NULL,
    quantity            DECIMAL(15,3) NOT NULL,
    created_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_dispatch_items_line UNIQUE (dispatch_id, sales_order_item_id),
    CONSTRAINT fk_dispatch_items_dispatch FOREIGN KEY (dispatch_id) REFERENCES dispatches (id) ON DELETE CASCADE,
    CONSTRAINT fk_dispatch_items_order_item FOREIGN KEY (sales_order_item_id) REFERENCES sales_order_items (id),
    CONSTRAINT ck_dispatch_items_quantity CHECK (quantity > 0)
) ENGINE = InnoDB;

CREATE TABLE payments (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    payment_no   VARCHAR(30)   NOT NULL,
    invoice_id   BIGINT        NOT NULL,
    payment_date DATE          NOT NULL,
    amount       DECIMAL(15,2) NOT NULL,
    mode         VARCHAR(20)   NOT NULL,
    reference_no VARCHAR(60)   NULL,
    received_by  BIGINT        NOT NULL,
    created_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_payments_no UNIQUE (payment_no),
    CONSTRAINT fk_payments_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id),
    CONSTRAINT fk_payments_received_by FOREIGN KEY (received_by) REFERENCES users (id),
    CONSTRAINT ck_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_payments_mode CHECK (mode IN ('CASH', 'UPI', 'NEFT', 'RTGS', 'CHEQUE', 'CARD')),
    KEY ix_payments_date (payment_date)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- Expenses and audit
-- ---------------------------------------------------------------------------

CREATE TABLE expenses (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    expense_no   VARCHAR(30)   NOT NULL,
    expense_date DATE          NOT NULL,
    category     VARCHAR(30)   NOT NULL,
    description  VARCHAR(255)  NOT NULL,
    payee        VARCHAR(150)  NULL,
    amount       DECIMAL(15,2) NOT NULL,
    tax_amount   DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    recorded_by  BIGINT        NOT NULL,
    created_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_expenses_no UNIQUE (expense_no),
    CONSTRAINT fk_expenses_recorded_by FOREIGN KEY (recorded_by) REFERENCES users (id),
    CONSTRAINT ck_expenses_amount CHECK (amount > 0),
    CONSTRAINT ck_expenses_tax CHECK (tax_amount >= 0),
    CONSTRAINT ck_expenses_category CHECK (category IN (
        'ELECTRICITY', 'FUEL', 'TRANSPORT', 'LABOUR', 'RENT', 'MAINTENANCE', 'PACKAGING_OVERHEAD', 'OTHER')),
    KEY ix_expenses_date (expense_date),
    KEY ix_expenses_category (category)
) ENGINE = InnoDB;

-- Append-only audit trail. Entries are never updated or deleted (see V2 triggers).
CREATE TABLE audit_logs (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    occurred_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    user_id     BIGINT       NULL,
    username    VARCHAR(50)  NULL,
    action      VARCHAR(60)  NOT NULL,
    entity_type VARCHAR(60)  NOT NULL,
    entity_id   VARCHAR(64)  NULL,
    details     TEXT         NULL,
    client_ip   VARCHAR(45)  NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_audit_logs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL,
    KEY ix_audit_logs_entity (entity_type, entity_id),
    KEY ix_audit_logs_occurred (occurred_at),
    KEY ix_audit_logs_user (user_id, occurred_at)
) ENGINE = InnoDB;
