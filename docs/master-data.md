# Master Data Management

Master data covers the records that sales, purchasing, production, and inventory refer to. Each module has list (search, filter, pagination), read, create, update, activate/deactivate, and delete endpoints.

## Modules

| Module | API base | Notes |
|---|---|---|
| Customers | `/api/customers` | Type `RETAILER` or `DISTRIBUTOR`. GSTIN optional. Credit limit. |
| Suppliers | `/api/suppliers` | GSTIN, address, state, contact person. Phone or email required. |
| Products | `/api/products` | SKU, category, pack size (grams), HSN, selling price, GST rate, unit. |
| Product categories | `/api/reference/product-categories` | Code is fixed after create. |
| Units | `/api/reference/units` | Code is fixed after create. |
| Raw materials | `/api/raw-materials` | SKU, unit, reorder level, valuation method. |
| Packaging materials | `/api/packaging-materials` | Same fields as raw materials (for example 200 g pouch, carton, label). |
| Price lists | `/api/price-lists` | Header plus product lines. Code is fixed after create. |
| BOMs | `/api/boms` | Versioned. Draft, active, inactive. |

Money uses `BigDecimal`. GST rates must be one of 0, 0.1, 0.25, 1.5, 3, 5, 12, 18, or 28.

## Validation

- Field errors return HTTP 400 as `application/problem+json` with an `errors` map keyed by field name.
- GSTIN: the two-digit prefix must equal the state code. The state name must match the state code (36 Indian states and union territories).
- Duplicate codes, SKUs, and GSTINs return HTTP 409.
- Price lists of the same customer type cannot have overlapping active date ranges (HTTP 409).
- Deleting an active BOM returns HTTP 422.

## Deactivate, do not delete

`DELETE` works only when no historical record refers to the master row. If any sales order, invoice, stock movement, BOM, or price line refers to it, the API returns HTTP 409 with the count of references and the message "Deactivate it instead." Use `POST /{id}/deactivate` to hide a record from new transactions. Use `POST /{id}/activate` to restore it.

## Roles

Access is enforced in the service layer with `@PreAuthorize`, using the constants in `security/Access.java`. The full role matrix is in `docs/access-control.md`.

Checked against the running backend: salesman creating a raw material, auditor creating a customer, and production creating a supplier each return HTTP 403.

## Seeding

Master records load from `database/seed/master_data.sql`. The script is idempotent: it uses `ON DUPLICATE KEY UPDATE` or `NOT EXISTS` guards, so it can run more than once.

```powershell
mysql --host=127.0.0.1 --port=3307 --protocol=TCP -unexora_app -p nexora_erp < database/seed/master_data.sql
```

The MySQL client stops at the first error. Use the `--host=127.0.0.1 --protocol=TCP` form in PowerShell. The form `-h127.0.0.1` does not work there.

Demo users and opening stock come from `DemoDataSeeder`, which runs at backend startup when `SEED_BENCHMARK_DATA=true`. Set `SEED_USER_PASSWORD` before starting the backend.
