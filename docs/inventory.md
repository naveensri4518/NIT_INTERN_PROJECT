# Inventory management

Stock lives in one append-only ledger, `stock_movements`. A balance is the sum of an item's ledger rows, read from the
views `v_raw_material_balances`, `v_packaging_material_balances` and `v_product_balances`. No balance is stored or edited.

Stock formula: opening + receipts − issues − sales + adjustments = closing. Each part is one or more movement types.

## Movement types

| Type | Sign | Source document | Posted by |
|---|---|---|---|
| `OPENING_STOCK` | in | opening | demo seed |
| `PURCHASE_RECEIPT` | in | purchase | receiving a purchase |
| `PRODUCTION_ISSUE` | out | production run | completing a run (BOM materials) |
| `PRODUCTION_WASTAGE` | out | production run | completing a run (BOM wastage %) |
| `PRODUCTION_OUTPUT` | in | production run | completing a run (finished product) |
| `SALES_DISPATCH` | out | dispatch | saving a dispatch |
| `SALES_RETURN` | in | sales return | sales-return posting |
| `STOCK_ADJUSTMENT` | either | adjustment or count | manual adjustment, physical count |

Every movement stores the document number, the source line, the unit, the user and the time. Receipts also store the
purchase rate per stock unit (`unit_cost`).

## Units and quantities

- Each item has one stock unit (its `unit_id`). Every stored quantity is in that unit, to three decimal places.
- Mass converts through a base of grams (KG = 1000 G). Volume converts through millilitres (L = 1000 ML). Count units
  convert through pieces (NOS and PCS = 1).
- Packets and cartons have no global size. A unit rule per item holds the size, for example 1 CTN = 24 PCS.
  `POST /api/inventory/unit-conversions` takes one side equal to the item's stock unit.
- A purchase in a unit with no rule for the item is rejected when the purchase is saved.
- A receipt needs the converted quantity to be exact to three decimals. A production issue is rounded half-up to three
  decimals.

## Transactions

- `InventoryService.record` is the only writer. It locks the item row, checks that the balance stays at or above zero,
  then inserts the row.
- A purchase receipt, production completion, dispatch, or physical count runs in one transaction. Items are locked in
  fixed order to avoid deadlocks. If one line fails, the whole document rolls back and no movement is kept.
- A dispatch line can not exceed the open quantity on its order line or the stock on hand. A production run can not
  issue more material than is in stock.

## Endpoints

| Method and path | Purpose | Roles (write) |
|---|---|---|
| `GET /api/inventory/balances?itemType=` | Balances with reorder level and low-stock flag | read: admin, production, auditor, owner |
| `GET /api/inventory/summary` | Counts and low-stock items | read |
| `GET /api/inventory/ledger?itemType=&itemId=&page=&size=` | Item history with running balance | read |
| `POST /api/inventory/adjustments` | Manual adjustment | admin, production |
| `POST /api/inventory/sales-returns` | Returned finished goods | admin, production |
| `POST /api/inventory/reconciliations` | Physical count; posts only the differences | admin, production |
| `GET/POST/DELETE /api/inventory/unit-conversions` | Item unit rules | read: operations; write: admin, production |
| `GET/POST /api/purchases`, `POST /{id}/receive`, `POST /{id}/cancel` | Purchases | read: operations; write: admin, production |
| `GET/POST /api/production-runs`, `POST /{id}/start`, `/complete`, `/cancel` | Production runs | read: operations; write: admin, production |
| `GET /api/dispatches`, `GET /open-orders`, `GET /remaining?salesOrderId=`, `POST /api/dispatches` | Dispatches | read: operations; write: admin, production |

Operations readers are admin, production, auditor and owner. A salesman has no access to these endpoints.

## Known limits

- Valuation is not applied. Receipts store the purchase rate, but no FIFO or weighted-average cost is calculated.
- A production run has a `wastage_quantity` column that is not used. Wastage is posted per material instead.
- A dispatch cannot be cancelled. Goods that come back are recorded as a sales return, which does not reduce the
  dispatched quantity on the order line.
- Low-stock alerts cover raw and packaging materials only. Products have no reorder level.
- The ledger for one item is loaded and totalled in memory. This is fine at current volumes, but it should move to a
  database window query before item histories grow large.
