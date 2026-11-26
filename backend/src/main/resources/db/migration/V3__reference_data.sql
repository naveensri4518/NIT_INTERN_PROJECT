-- V3: reference data required by every installation.
-- Business seed data (benchmark scenario) is loaded by the application only when SEED_BENCHMARK_DATA=true.

INSERT INTO roles (code, name, description) VALUES
    ('SALESMAN',   'Salesman',   'Creates sales orders and manages customers'),
    ('ADMIN',      'Administrator', 'Manages users, masters, invoices, payments and dispatch'),
    ('PRODUCTION', 'Production', 'Manages BOMs, production runs, raw materials and stock'),
    ('AUDITOR',    'Auditor',    'Read-only access to registers, GST and stock reports'),
    ('OWNER',      'Owner',      'Read-only access to business overview and analytics');

INSERT INTO units_of_measure (code, name, unit_type) VALUES
    ('KG',  'Kilogram',   'MASS'),
    ('G',   'Gram',       'MASS'),
    ('L',   'Litre',      'VOLUME'),
    ('ML',  'Millilitre', 'VOLUME'),
    ('NOS', 'Numbers',    'COUNT'),
    ('PKT', 'Packet',     'COUNT');

INSERT INTO product_categories (code, name, description) VALUES
    ('MUR', 'Murukku', 'Traditional South Indian murukku varieties'),
    ('MIX', 'Mixture', 'Savoury mixture and namkeen'),
    ('CHP', 'Chips',   'Fried chips and wafers'),
    ('SWT', 'Sweets',  'Mithai and sweets');

-- System account used for automated postings (seed data, scheduled jobs).
-- Disabled: its password hash is not a valid BCrypt value, so it cannot log in.
INSERT INTO users (username, email, full_name, password_hash, active) VALUES
    ('system', 'system@nexora.local', 'System account', '{disabled}', FALSE);
