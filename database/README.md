# Database

NEXORA ERP stores all business data in MySQL 8.0 or later. Nothing is stored in browser storage.

## Who creates what

| Step | Who runs it | How |
|------|-------------|-----|
| Create the `nexora_erp` database (utf8mb4) | A MySQL administrator, once | `schema/001_create_database.sql` |
| Create the table structure, views, and triggers | The backend, on startup | Flyway runs `backend/src/main/resources/db/migration/` |
| Load reference data (roles, units, categories, system account) | The backend, on startup | Flyway migration `V3__reference_data.sql` |
| Load the NIT benchmark scenario | The backend, when `SEED_BENCHMARK_DATA=true` | `BenchmarkDataSeeder` (runs only on an empty database) |

Flyway migrations are versioned and never edited after they have run. A schema change is a new
`V<n>__...sql` file. Hibernate runs in `validate` mode, so a mismatch between the entities and the
schema stops the backend at startup.

## Migrations

| File | Contents |
|------|----------|
| `V1__core_schema.sql` | 24 tables: users and roles, masters, BOMs, purchases, production runs, the stock ledger, sales, invoices, dispatch, payments, expenses, audit logs. Foreign keys, unique keys, indexes, and CHECK constraints. |
| `V2__stock_views_and_ledger_guards.sql` | Balance views (`v_raw_material_balances`, `v_packaging_material_balances`, `v_product_balances`) and triggers that block UPDATE and DELETE on `stock_movements` and `audit_logs`. |
| `V3__reference_data.sql` | Five roles, six units of measure, four product categories, and the disabled `system` account. |

## Key design rules

- **Money and quantities** are `DECIMAL`. Amounts use `DECIMAL(15,2)`, rates use `DECIMAL(15,4)`, and quantities use `DECIMAL(15,3)`.
- **Stock is a ledger.** `stock_movements` holds signed quantities. Each row points to exactly one item (raw material, packaging material, or product), and a CHECK constraint enforces that. Balances come from the views and are never stored.
- **Movements are immutable.** Triggers reject UPDATE and DELETE. Corrections are new reversing movements.
- **Historical documents keep snapshots.** Invoices store the customer GSTIN, place of supply, HSN code, GST rate, and unit price at issue time, so later master changes do not rewrite them.
- **One active BOM per product.** The `boms.active_product_id` generated column is unique, and it is NULL for non-active BOMs.
- **Timestamps** are `DATETIME(6)` in UTC.

## Setup

1. Start MySQL 8.x.
2. Run `schema/001_create_database.sql` as an administrator.
3. Create a dedicated application user with access to `nexora_erp` only. The commands are in the script comments.
4. Start the backend with the database variables set (see `backend/.env.example`). Flyway creates the schema on the first run.

### Server requirement for triggers

MySQL refuses to create triggers when binary logging is on and the user lacks SUPER, unless the server
variable `log_bin_trust_function_creators` is enabled. Choose one of these before the first backend start:

- Enable the variable on the server (development): `SET GLOBAL log_bin_trust_function_creators = 1;`
- Grant the application user the privilege, or run the migration with an administrator account (production).
- Disable binary logging on a development-only server.

The backend fails at V2 with error 1419 when none of these is in place.
