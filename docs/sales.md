# Sales orders

## Lifecycle

| Status | Meaning | Moves to |
|---|---|---|
| `SUBMITTED` | A salesman submitted the order. It waits for an administrator. | `APPROVED`, `REJECTED` |
| `APPROVED` | Stock is checked and reserved. Ready for invoicing or dispatch. | `INVOICED`, `PARTIALLY_DISPATCHED`, `DISPATCHED` |
| `REJECTED` | The administrator rejected the order. Final. | none |
| `INVOICED` | A live GST invoice exists. | `PARTIALLY_DISPATCHED`, `DISPATCHED` |
| `PARTIALLY_DISPATCHED` | Some lines have shipped. | `DISPATCHED` |
| `DISPATCHED` | Every line has shipped. Final. | none |

Each change is written to the order history: submitted, edited, approved, approved in part, rejected, invoiced, invoice
cancelled, dispatched, partly dispatched.

## Stock rule

Available finished goods = on-hand stock − open quantity reserved by other orders.

- An `APPROVED`, `INVOICED` or `PARTIALLY_DISPATCHED` order reserves its open quantity (ordered minus dispatched).
- A `SUBMITTED` order reserves nothing, so it cannot block another order.

On approval, every line is checked against the available stock. Products are locked in id order, so two approvals
cannot promise the same stock. If any line is short, approval is refused with the shortage:

> Insufficient finished-goods stock. MUR-THN-200: requested 120, available 88, shortage 32.

### Partial fulfilment

Partial approval is never automatic. The administrator must:

1. tick "Authorise partial fulfilment" and
2. enter a reason.

Then each short line is reduced to the available quantity. The original quantity stays on the line, and the history
records the reason, the administrator and the change. The order total is recalculated.

### NIT benchmark

| Step | On hand | Reserved by others | Available | Result |
|---|---|---|---|---|
| Production | 238 | 0 | 238 | |
| Retailer A (150) approved | 238 | 150 | 88 | A approved |
| Distributor B (120) approval | 238 | 150 | 88 | refused, shortage 32 |
| A dispatched (150) | 88 | 0 | 88 | A dispatched |
| B approved in part (120 → 88) | 88 | 0 | 0 | B approved, original 120 kept |

Test: `SalesOrderBenchmarkTest`.

## Prices

Prices come from the server. A customer's price list wins over the product's selling price. The product search shows the
price and its source (`PRICE_LIST <code>` or `PRODUCT_MASTER`).

An administrator can change a line's price while the order is `SUBMITTED`. The change needs a reason. The list price is
kept on the line.

## Access

- A salesman creates orders, searches products, and sees only their own orders and customers.
- An administrator sees all orders, edits lines and prices, reads availability, approves, rejects, and invoices.
- Auditors and owners read orders and the customer-sales report.
- Other salesmen's orders return "not found", so order numbers cannot be probed.

## Endpoints

| Method and path | Purpose | Roles |
|---|---|---|
| `GET /api/sales/products?customerId=&q=&limit=` | Products priced for the customer, with available stock | commercial readers |
| `POST /api/sales-orders` | Submit an order | admin, salesman |
| `GET /api/sales-orders?status=&customerId=&from=&to=` | Order history (own only for salesmen) | commercial readers |
| `GET /api/sales-orders/{id}` | Order detail with lines and history | commercial readers |
| `PUT /api/sales-orders/{id}/lines` | Edit lines and prices of a submitted order | admin |
| `GET /api/sales-orders/{id}/availability` | Stock check per line | admin |
| `POST /api/sales-orders/{id}/approve` | Approve, or approve in part with authorisation | admin |
| `POST /api/sales-orders/{id}/reject` | Reject a submitted order | admin |
| `GET /api/sales-orders/customer-sales?from=&to=` | Sales by customer | commercial readers (own customers for salesmen) |
| `POST /api/invoices` | Move an approved order to invoicing | admin |

## Limits

- Customer credit limits are stored but not checked when an order is submitted.
- Only a submitted order can be edited, and a salesman cannot change an order after submitting it.
- Partial fulfilment happens at approval. Later dispatches are checked against the stock on hand, but nothing reserves
  stock for a line that was reduced after dispatch started.
- Cancelling an invoice after dispatch leaves the order status as it is.
- Product search uses today's date (India time) to pick the price list. The order uses its own order date.
- The status rename in V8 was checked against an empty dev database. It has not been run on live order rows.
- The mobile order screen has been built and compiled, but not tested on a phone. The one-minute target has not been
  timed.
