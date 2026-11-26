# Reporting and audit trail

This document covers the management reports, their exports, the GST summaries, and the audit trail.

## Who can use what

| Area | Roles |
|---|---|
| Reports (all 16, read-only) | Admin, Auditor, Owner |
| Audit trail (read-only) | Admin, Auditor |
| Changing business records | Admin and Production, as before. Auditors cannot change any business record. |

Auditors can read every report and the audit trail. Every write endpoint refuses them with 403. The audit table itself
refuses updates and deletes in the database (triggers from migration V2), so no role can change the history.

## Reports

Each report is computed from the stored records when it is run. The figures are not stored or estimated.

| Report | Source | Filters used |
|---|---|---|
| Monthly sales register | Invoices and credit notes, by month | Date range, customer, transaction type (INVOICE or CREDIT_NOTE) |
| Customer-wise sales | Invoices and credit notes, by customer | Date range, customer |
| Product-wise sales | Invoice and credit note lines, by product | Date range, customer, product |
| GST outward supply summary | Invoice and credit note lines, by category and rate | Date range, customer |
| Purchase register | Received purchases and their lines | Date range, supplier, transaction type (RAW_MATERIAL or PACKAGING_MATERIAL) |
| Raw material stock summary | Stock ledger, opening to closing, with weighted average value | Date range |
| Packaging stock summary | Stock ledger, opening to closing, with weighted average value | Date range |
| Finished goods stock summary | Stock ledger, opening to closing | Date range, product |
| Stock ledger | Every movement, with the running balance of its item | Date range, product, transaction type (movement type) |
| Production report | Completed production runs | Date range, product |
| Planned versus actual consumption | Run lines, planned and actual, with totals by material | Date range, product, transaction type |
| Yield and wastage | Run output, and damaged quantity by material | Date range, product |
| Cost per packet | Cost stored on each completed run | Date range, product |
| Customer collections | Active payments and their allocations | Date range, customer, transaction type (payment mode) |
| Outstanding receivables | Open invoices as of a date | As-of date, customer |
| Receivables ageing | Outstanding balance by days past due | As-of date, customer |

The filters a report does not use are ignored. Each report lists its filters in the catalogue (`GET /api/reports`).

### Definitions

- **Cancelled invoices** are excluded from every sales report.
- **Credit notes** count in the month or period they are dated.
- **Outstanding** = invoice total − credit notes − active payments dated on or before the as-of date. This matches the
  receivables screen.
- **Ageing** counts days past the due date, or past the invoice date when no due date is set. The total of the ageing
  report equals the total of the outstanding report.
- **Closing stock** = opening + received + issued + wastage + adjustments. It equals the stock balance on the closing date.
- **Weighted average value** replays the stock ledger in id order. It uses the same rules as the costing module.
- **Days** are business days in Asia/Kolkata. The database stores timestamps in UTC, and the report converts the day
  boundaries to UTC before it compares them.

## GST summaries

The GST outward summary is laid out to match the GSTR-1 and GSTR-3B tables. It does not file anything, and the system has
no connection to the GST portal. Check every figure against your books before entering it in the portal.

| Section | Maps to |
|---|---|
| Outward supplies by category and rate | GSTR-1 table 4A (registered buyers), table 5 (B2C large), table 7 (B2C small). Credit notes to registered buyers are 9B, and to unregistered buyers 9C. |
| GSTR-3B table 3.1(a) | Outward taxable supplies, net of credit notes dated in the period. |
| HSN summary | GSTR-1 table 12. Invoices only. |

Classification rules:

- A buyer with a GSTIN is B2B, using the GSTIN stored on the invoice.
- A buyer without a GSTIN is B2CL when the invoice is inter-state and above Rs 2,50,000. Otherwise it is B2CS.

Not produced: rows 3.1(b) to 3.1(e) of GSTR-3B (zero-rated, nil-rated and exempt supplies), since products are taxed at a
single rate and the system does not record exemptions. The purchase register shows tax on purchases, but it does not decide
input tax credit eligibility. Use GSTR-2B to check that before claiming it in GSTR-3B table 4.

## Exports

Each report exports as:

- **CSV**: UTF-8 with a byte order mark, so spreadsheet software reads the characters correctly. Numbers keep full
  precision, and each section is written under its title.
- **Excel (.xlsx)**: a Summary sheet with the filters and notes, then one sheet per section. Numbers are numeric cells and
  money is formatted with two decimals.
- **PDF**: A4 landscape, with Indian digit grouping (for example 1,23,456.50).

All three formats come from the same document, so they show the same figures. An export recalculates nothing.

## Audit trail

Each entry records:

- the user (username and, where the user exists, the user record);
- the action (for example `INVOICE_CANCELLED`);
- the entity type and the record ID;
- the previous values (`before_values`) and the updated values (`after_values`), as JSON, where the change applies;
- the time, in UTC, and the client address.

Changes to these records carry the before and after values:

- invoices: issue and cancellation (status, totals, cancellation reason);
- credit notes: issue (totals and reason);
- payments: receipt and void (status, amount, mode, reference);
- production runs: planning, start, completion and cancellation. Completion records the actual quantity, damage and
  expenses for each material line.

Other actions, such as sign-ins, stock movements, and master-data edits, record their details as text. The audit trail is
read at `GET /api/audit-logs` (filters: record type, record ID, user, action, date range) and, for one record,
`GET /api/audit-logs/trail?entityType=&entityId=` (oldest first, with values).

The audit table is append-only. The database rejects updates and deletes on it.

## Limitations

- Reports read whole tables and aggregate in memory. This is fine for the current data volume. A large stock ledger will
  make the stock ledger report slower, and that report would then need paging.
- The GST summary treats every product as taxed at the rate on its invoice line. It does not record exemptions, so the
  zero-rated and exempt rows of GSTR-3B are not produced.
- Customer master and product master edits still record only the changed record's identity, not the values before and
  after. Extend the change capture in `CustomerService` and the material services if you need it.
- The Reports screen has no charts. Every figure is a table.
