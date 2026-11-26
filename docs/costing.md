# Product costing and profitability

This document describes how NEXORA ERP costs a production run and how it reports profitability. The calculations are
in `CostingService`, `ProductCosting` and `WeightedAverageCosting` in the backend.

## What a run costs

A completed run has six cost components:

| Component | Source |
|---|---|
| Raw materials | Actual issued quantity of each raw material × its weighted average rate at the time of the run |
| Packaging | Actual issued quantity of each packaging item × its weighted average rate |
| Labour | Labour expense entered when the run is completed |
| Gas | Gas expense entered when the run is completed |
| Electricity | Electricity expense entered when the run is completed |
| Other overheads | Other overhead expense entered when the run is completed |

Total run cost = raw materials + packaging + labour + gas + electricity + other overheads.

Cost per packet = total run cost ÷ good packets produced. Estimated margin per packet = selling price − cost per packet.
Estimated gross margin % = margin per packet ÷ selling price × 100.

## Weighted average valuation

The rate of a material is the value of the stock on hand divided by its quantity on hand. This is a moving average.

- Opening stock and purchase receipts add quantity and value. A purchase adds its taxable amount divided by its
  quantity, as the unit cost.
- An issue takes quantity out at the rate in force just before the issue. The value removed is the same quantity
  multiplied by that rate.
- A stock adjustment that adds stock with no unit cost is valued at the current rate, so it does not change the average.
  To enter opening stock at a known cost, give a unit cost on the adjustment. The stock operations screen has this field.
- When no stock is on hand, the rate falls back to the material's standard cost.

The rate is rounded half up to 4 decimal places. Stock value is kept exact and is never rounded while it is replayed.

Benchmark check: flour opening 100 kg at ₹42 and purchase 60 kg at ₹45 gives (4,200 + 2,700) ÷ 160 = ₹43.125 per kg.
Issuing 40 kg costs ₹1,725.00.

## When the cost is fixed

A run is costed when it is completed, in the same transaction that posts its stock. Before the run posts, each material
it uses is locked, and its rate is read from the ledger rows posted before the run. The run then stores:

- the rate and cost of each material line;
- the raw material, packaging and overhead totals;
- the total run cost and cost per packet;
- the selling price of the product at that moment;
- the costing method and the time it was costed.

A later purchase or price change does not alter a completed run. Its cost is read from the stored snapshot.

## Runs completed before costing

Runs completed before costing existed have no snapshot. The admin action "Cost older runs" (`POST /api/costing/backfill`)
costs them. It recomputes each rate from the ledger rows posted before the run's first stock posting, which gives the
same rate the run would have had. These runs are marked `WEIGHTED_AVERAGE_BACKFILLED`. Their selling price is the price
in force when the backfill runs, because the price at the time was not recorded.

## Assumptions

- Costing always uses weighted average. The `valuationMethod` field on a material (FIFO, weighted average, standard
  cost) does not change the costing. It is recorded but not applied here.
- Damaged units are costed. They were taken from stock for the run, so their cost belongs to the run.
- Labour, gas, electricity and other overheads are entered per run. They are not allocated from the expense ledger.
  The `expenses` table is not linked to runs.
- Purchase unit costs exclude GST, because GST is recoverable and is not part of inventory cost.
- Revenue for a product is the sum over its costed runs of selling price × good packets, using each run's stored price.
  The "current price" column on the costing page shows the price today, for comparison only.
- The NIT benchmark gives no selling price for the packet. The tests use ₹40 as an example.
- Ledger rows are replayed in id order. Ids increase as rows are inserted, so this matches posting order.

## Access

| Action | Roles |
|---|---|
| Read run costs and product profitability | Admin, Auditor, Owner |
| Record overheads when completing a run | Admin, Production (as before) |
| Cost older runs | Admin |

Production users can enter overheads but cannot read margins.

## API

- `GET /api/costing/runs?productId=&from=&to=` — completed runs with cost per packet and margin.
- `GET /api/costing/runs/{id}` — one run's breakdown, with the rate and cost of each material.
- `GET /api/costing/products?from=&to=` — profitability per product over costed runs.
- `POST /api/costing/backfill` — costs completed runs that have no snapshot (admin).
- `POST /api/inventory/adjustments` — accepts an optional `unitCost` when stock is added.
- `POST /api/production-runs/{id}/complete` — accepts optional `electricityExpense` and `otherOverheadExpense`.
  `gasPowerExpense` is the gas amount. The field keeps its original name.

## Benchmark result

| Item | Amount (₹) |
|---|---|
| Flour 40 kg at 43.125 | 1,725.00 |
| Oil 10.5 L at 140 | 1,470.00 |
| Spice mix 1.2 kg at 200 | 240.00 |
| Raw materials | 3,435.00 |
| Pouches 194 at 2.50 | 485.00 |
| Cartons 9 at 15 | 135.00 |
| Packaging | 620.00 |
| Labour | 1,200.00 |
| Gas | 600.00 |
| **Total run cost** | **5,855.00** |
| Good packets | 188 |
| **Cost per packet** | **31.1436** (₹31.14) |

Pouches: 194 were issued, and 6 of those were damaged. The tests treat the 6 as the difference between issued and good
packets. The brief does not say how many were damaged.
