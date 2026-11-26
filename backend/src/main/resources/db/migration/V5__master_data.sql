-- V5: master data management.
--  * Customers: customer type (RETAILER / DISTRIBUTOR), state name, billing address (renamed from address).
--  * Suppliers: state name and contact person.
--  * Raw and packaging materials: current valuation method.
--  * Units and product categories: active flag, so they can be deactivated instead of deleted.
--  * Price lists: dated price schedules per customer type, with one price per product per list.

ALTER TABLE customers
    ADD COLUMN customer_type VARCHAR(20) NOT NULL DEFAULT 'RETAILER',
    ADD COLUMN state_name VARCHAR(60) NULL,
    ADD CONSTRAINT ck_customers_type CHECK (customer_type IN ('RETAILER', 'DISTRIBUTOR'));

ALTER TABLE customers CHANGE COLUMN address billing_address VARCHAR(255) NULL;

UPDATE customers SET state_name = 'Tamil Nadu' WHERE state_code = '33';

ALTER TABLE suppliers
    ADD COLUMN state_name VARCHAR(60) NULL,
    ADD COLUMN contact_person VARCHAR(120) NULL;

UPDATE suppliers SET state_name = 'Tamil Nadu' WHERE state_code = '33';

ALTER TABLE raw_materials
    ADD COLUMN valuation_method VARCHAR(30) NOT NULL DEFAULT 'WEIGHTED_AVERAGE',
    ADD CONSTRAINT ck_raw_materials_valuation CHECK (valuation_method IN ('FIFO', 'WEIGHTED_AVERAGE', 'STANDARD_COST'));

ALTER TABLE packaging_materials
    ADD COLUMN valuation_method VARCHAR(30) NOT NULL DEFAULT 'WEIGHTED_AVERAGE',
    ADD CONSTRAINT ck_packaging_valuation CHECK (valuation_method IN ('FIFO', 'WEIGHTED_AVERAGE', 'STANDARD_COST'));

ALTER TABLE units_of_measure
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE product_categories
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE price_lists (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    code           VARCHAR(30)  NOT NULL,
    name           VARCHAR(120) NOT NULL,
    customer_type  VARCHAR(20)  NULL,
    effective_from DATE         NOT NULL,
    effective_to   DATE         NULL,
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    notes          VARCHAR(500) NULL,
    created_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_price_lists_code UNIQUE (code),
    CONSTRAINT ck_price_lists_type CHECK (customer_type IS NULL OR customer_type IN ('RETAILER', 'DISTRIBUTOR')),
    CONSTRAINT ck_price_lists_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    KEY ix_price_lists_type_dates (customer_type, effective_from)
) ENGINE = InnoDB;

CREATE TABLE price_list_items (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    price_list_id BIGINT        NOT NULL,
    product_id    BIGINT        NOT NULL,
    unit_price    DECIMAL(15,2) NOT NULL,
    created_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_price_list_items_product UNIQUE (price_list_id, product_id),
    CONSTRAINT fk_price_list_items_list FOREIGN KEY (price_list_id) REFERENCES price_lists (id) ON DELETE CASCADE,
    CONSTRAINT fk_price_list_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_price_list_items_price CHECK (unit_price >= 0),
    KEY ix_price_list_items_product (product_id)
) ENGINE = InnoDB;
