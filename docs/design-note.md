# NEXORA ERP: Design Note

## 1. System architecture

NEXORA ERP is a modular monolith. A Spring Boot 3.5 application (Java 21) serves a JSON API. A React single-page
app calls it. MySQL 8 holds all data, and Flyway migrations (V1 to V11) build the schema.

```
Browser (React SPA) --HTTPS/JSON, HttpOnly cookie--> Spring Boot API --JPA--> MySQL 8
                                                     controller > service > repository
```

Rules that shape the code:

- Only services start transactions. Controllers do not touch repositories.
- Business arithmetic is in pure classes (`GstCalculator`, `ProductionVariance`, `ProductCosting`,
  `WeightedAverageCosting`), so each rule has unit tests without a database.
- Money is `BigDecimal` (amounts scale 2, rates scale 4, quantities scale 3). No `double` is used for money.
- The browser never calculates tax or totals. It formats figures the server returns.
- Authentication uses an HttpOnly session cookie set with `SameSite=Strict`. A custom `X-Requested-With` header is
  required on cookie-authenticated writes, which blocks cross-site form posts.

## 2. Entity relationships

```mermaid
erDiagram
    USERS }o--o{ ROLES : "user_roles"
    PRODUCT_CATEGORIES ||--o{ PRODUCTS : classifies
    PRODUCTS ||--o{ BOMS : "has versions"
    BOMS ||--o{ BOM_ITEMS : "lines (one material each)"
    RAW_MATERIALS ||--o{ BOM_ITEMS : used_in
    PACKAGING_MATERIALS ||--o{ BOM_ITEMS : used_in
    BOMS ||--o{ PRODUCTION_RUNS : planned_from
    SUPPLIERS ||--o{ PURCHASES : supplies
    PURCHASES ||--o{ PURCHASE_ITEMS : contains
    PRODUCTION_RUNS ||--o{ PRODUCTION_RUN_LINES : consumes
    CUSTOMERS ||--o{ SALES_ORDERS : places
    SALES_ORDERS ||--o{ SALES_ORDER_ITEMS : contains
    PRODUCTS ||--o{ SALES_ORDER_ITEMS : sold_as
    SALES_ORDERS ||--o| INVOICES : billed_by
    INVOICES ||--o{ INVOICE_ITEMS : lines
    SALES_ORDERS ||--o{ DISPATCHES : shipped_by
    INVOICES ||--o{ DISPATCHES : against
    INVOICES ||--o{ PAYMENT_ALLOCATIONS : settled_by
    PAYMENTS ||--o{ PAYMENT_ALLOCATIONS : allocates
    INVOICES ||--o{ CREDIT_NOTES : reversed_by
    STOCK_MOVEMENTS }o--|| RAW_MATERIALS : "one item per row"
    STOCK_MOVEMENTS }o--|| PACKAGING_MATERIALS : "one item per row"
    STOCK_MOVEMENTS }o--|| PRODUCTS : "one item per row"
    USERS ||--o{ AUDIT_LOGS : performs
```

Relationships that matter for correctness:

- **Snapshots.** Invoice lines keep the HSN code, GST rate and unit price as issued. A later master change does not
  alter an issued invoice.
- **One active BOM per product.** A generated column is unique for active BOMs only.
- **Each stock row points to exactly one item.** A check constraint enforces this across the three item columns.
- **Foreign keys link documents to masters.** Document lines cascade with their parent. Master references have no cascade,
  so the database refuses to delete a master that a document still uses.

## 3. Inventory ledger

`stock_movements` is append-only. Each row holds a signed quantity, a movement type, a document number, the item,
the user and a timestamp. Positive rows add stock (receipts, opening stock, output). Negative rows remove it (issues,
wastage, dispatches). `StockMovementType` defines the expected sign for each type, and callers must supply a quantity with that sign.

- **Balances are derived.** The views `v_raw_material_balances`, `v_packaging_material_balances` and
  `v_product_balances` sum the ledger. No balance is stored or edited.
- **Corrections are reversing rows.** Triggers reject `UPDATE` and `DELETE` on `stock_movements` and `audit_logs`.
- **Overdraw is blocked.** `InventoryService.record` locks the item row, checks that the balance stays at or above
  zero, then inserts. A document (purchase receipt, run completion, dispatch) posts all its rows in one transaction, so
  any failure leaves no partial stock change.
- **Lock order.** Items are locked in the same order by every posting, which prevents deadlocks between documents.

## 4. BOM consumption and production variance

For a run, the operator enters the number of batches. Each BOM line gives:

| Quantity | Formula |
|----------|---------|
| Expected output | `batchOutputQuantity × batches` |
| Standard quantity | `bomQuantity × batches`, rounded to 3 decimals |
| Planned quantity | `standard + standard × wastagePercent ÷ 100` (wastage rounded to 3 decimals) |
| Actual quantity | Entered at completion, from the ledger issue |
| Consumption variance % | `(actual − planned) ÷ planned × 100`, rounded to 2 decimals |
| Yield variance % | `(good − expected) ÷ expected × 100`, rounded to 2 decimals |

Alerts use strict inequality: a variance is flagged when its absolute value is greater than the run's tolerance, so a
variance equal to the tolerance is not flagged. A planned quantity of zero flags any actual use, because a percentage
is undefined. Tolerances are stored on each run when it is planned, so later setting changes do not alter it.

Benchmark example: Murukku run, 40 kg flour planned and issued (0.00%), 10 L oil planned and 10.5 L issued (+5.00%),
200 expected and 188 good packets (−6.00%).

## 5. Costing and weighted average valuation

Materials are valued by moving weighted average (`WeightedAverageCosting`).

- A receipt adds its quantity and its value (quantity × unit cost).
- An issue leaves the rate unchanged and removes `quantity × rate` from the value.
- The rate is `value ÷ quantity`, rounded to 4 decimals. The value is kept exact, so rounding does not drift the stock value.
- With no stock on hand, the rate falls back to the material's standard cost.

Benchmark example: 100 kg at ₹42 plus 60 kg at ₹45 gives (4,200 + 2,700) ÷ 160 = ₹43.125 per kg, so 40 kg issued costs
₹1,725.00.

A production run's cost is the sum of its line costs. Each line cost is `quantity × rate`, rounded half-up to paise. Labour
and gas or power are added as entered. The material rates are locked while the run is costed, and the cost is
snapshotted when the run completes, so later receipts do not change a completed run. Cost per packet is
`total run cost ÷ good packets`, rounded to 4 decimals. For the benchmark, ₹5,855.00 ÷ 188 = ₹31.1436.

## 6. GST calculation

The supply type comes from the customer's state code compared with the company's state code (`COMPANY_STATE_CODE`).

- **Taxable value** is quantity × unit price, rounded to paise.
- **Tax** is `taxable × rate ÷ 100`, rounded half-up to paise. The rate is the full GST rate (for example 5 for 5%).
- **Intra-state supply** splits the tax. CGST is half the tax, rounded half-up. SGST is the remainder, so CGST and SGST
  always add to the tax. IGST is zero.
- **Inter-state supply** carries the whole tax as IGST. CGST and SGST are zero.
- **Invoice total** is taxable value plus tax.

Benchmark example: 150 packets at ₹50 gives a taxable value of ₹7,500.00. At 5% intra-state, CGST is ₹187.50, SGST is
₹187.50 and the total is ₹7,875.00. The invoice number follows `INV/{FY}/{0000}`, where FY runs from April to March. Numbers
come from a `document_sequences` row locked inside the issuing transaction, so parallel issues cannot create duplicates.

GSTR-3B and GST registers are summaries of this data. They are informational. Nothing is filed.

## 7. Known limitations

- The sign-in token stays valid until it expires, even after a user is deactivated.
- Validation runs before authorization, so an incomplete request from an unauthorized user returns 400, not 403.
- Concurrency is tested for invoicing, run completion and first-of-year numbering. Load testing is not done.
- Hosting is not verified. See [deployment.md](deployment.md).
