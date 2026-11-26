# Owner dashboard

The owner dashboard is at `/dashboard` for admins, owners and auditors. Sales and production users see their module list
on the same route. The data comes from one endpoint, `GET /api/dashboard?from=&to=`, which is read-only.

## Dates

- `from` and `to` default to the current month to today, in Asia/Kolkata.
- The period cards (sales, variance alerts, flagged runs, and the period alerts) use `from` to `to`.
- The outstanding, stock-value and ageing figures are as of `to`.
- The twelve-month charts (sales trend, revenue versus cost, production output) end at `to`.
- Today's orders and today's production always use today, whatever the period.
- Finished goods availability and low stock are current balances, not period figures.

## Cards

| Card | Definition | Source |
|---|---|---|
| Today's orders | Orders dated today, excluding drafts and rejected orders. Awaiting approval counts submitted orders. | `sales_orders` |
| Sales in period | Invoices (not cancelled) in the period, less credit notes dated in the period | `invoices`, `credit_notes` |
| Total outstanding | Invoice total less credit notes and active payments, as of `to`. Same calculation as the receivables screen. | `SalesReports.openInvoices` |
| Raw material stock | Weighted average value of raw materials at `to` | Stock ledger replayed for raw items (`StockReports.closingValue`) |
| Finished goods available | Total finished stock. Products short are those whose stock is below open order demand. | Movement sums by product, order lines, dispatch lines |
| Today's production | Runs dated today: open runs, completed runs, expected and good packets | `production_runs` |
| Production variance alerts | Completed runs in the period flagged for yield or consumption | `production_runs.flagged` |
| Low stock alerts | Raw and packaging items at or below a positive reorder level | Movement sums, master reorder levels |

Open demand = quantity on approved, invoiced or partly dispatched orders, less quantity already dispatched on those
orders.

## Charts

- **Monthly sales trend**: invoiced and net sales for each of the last twelve months.
- **Revenue versus production cost**: net sales against the total cost of completed runs, by month.
- **Production output**: expected and good packets from completed runs, by month.
- **Product-wise sales**: invoiced value by product in the period, top ten.
- **Material consumption**: material cost of completed runs in the period, top ten. Cost is used because units differ.
- **Outstanding receivables**: outstanding balance grouped by days past due, as of `to`.

## Alerts

Each alert shows the total count and up to ten items.

1. Low raw material stock (raw and packaging, at or below reorder level)
2. Insufficient finished goods (stock below open order demand)
3. Production yield variance (flagged completed runs, most recent first)
4. Excess material consumption (lines flagged for consumption where issued is above plan)
5. Pending orders (submitted, waiting for approval, oldest first)
6. Outstanding payments (customers with invoices past their due date, largest overdue first)

## Efficiency

- Each card and chart is one SQL query that aggregates in the database. The service never loads entities for the
  dashboard.
- Two calculations read data in the application: the receivables balance per invoice, and the weighted average stock value.
  Both are the same calculations the reports use, so the dashboard and the reports agree. Both scan their tables on each
  request. If the ledger or invoice count grows large, these are the first places to add a stored summary.
- Every query is bounded: charts and alert lists are limited to ten rows, and the trend is fixed at twelve months.

## Verification

`DashboardTest` checks the dashboard against other reads of the same data: sales against the sales register,
outstanding against the receivables endpoint, finished goods against the balances endpoint, raw stock value against the
raw material stock report. It also checks that a new pending order, a material below its reorder level, and a flagged
production run each appear in the dashboard.
