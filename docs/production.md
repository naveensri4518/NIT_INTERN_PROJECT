# Bill of materials and production

## Recipes (BOM)

A product has one BOM version per recipe change. Each version has a batch output (the expected yield of one batch)
and lines for raw materials and packaging. Each line has a standard quantity and a wastage allowance percentage. The
unit of a line is the material's stock unit.

- Only drafts can be edited. An active or inactive version is never changed, so a historical run always points at the
  exact recipe it used.
- A version can be activated only if it has at least one raw material line and one packaging line.
- Activating a version makes the previous active version inactive. Only the active version can be planned.

## Planning a run

`POST /api/production-runs` takes the BOM, the batch count, the run date and the supervisor. Planning moves no stock.
The run stores:

- the BOM version it was planned with, and the batch count
- the expected output: batch output × batch count
- for each material: standard quantity = BOM quantity × batch count, and planned quantity = standard + standard × wastage %
- the consumption and yield tolerances in force at that time

`GET /api/production-runs/preview?bomId=&batchCount=` shows the planned quantities and the stock on hand before a run
is planned. Any shortage is shown, but planning is still allowed.

## Completing a run

`POST /api/production-runs/{id}/complete` takes:

- the good output
- labour expense and gas and power expense (stored on the run, not posted to a cost account)
- for each material line: the actual issued quantity and the damaged quantity (damaged is part of the issue, and cannot exceed it)

Completion runs in one transaction:

1. Locks the run row and checks it is still open. A completed or cancelled run is refused.
2. Checks that the lines cover every material on the run exactly once.
3. Posts, for each material, `PRODUCTION_ISSUE` for issued minus damaged, and `PRODUCTION_WASTAGE` for damaged.
4. Posts `PRODUCTION_OUTPUT` for the good output.
5. Stores the variances on each line and on the run, and sets the run to COMPLETED.

If any movement fails (for example, a material is short), the whole transaction rolls back and the run stays open. A
second completion is refused by the status check under the run lock, and the ledger has a unique index on each
document line, so a duplicate posting cannot be written.

## Variance rules

- Consumption variance % = (actual issued − planned) / planned × 100. If planned is zero, any use is flagged.
- Yield variance % = (good output − expected output) / expected output × 100.
- A variance is flagged when its absolute value is greater than the tolerance. A variance equal to the tolerance is not.
- Default tolerance: 3 %. Administrators change it on the report page, and it applies to runs planned afterwards.
- A run is flagged if its yield or any material variance is flagged.

## NIT benchmark

Murukku 200 g, one batch: expected output 200, good output 188. The test `ProductionBenchmarkTest` checks:

| Item | Planned | Actual | Result |
|---|---|---|---|
| Flour | 40 kg | 40 kg | closing 120 kg, variance 0 % |
| Oil | 10 L | 10.5 L | closing 19.5 L, variance +5 % (flagged) |
| Spice mix | 1.2 kg | 1.2 kg | variance 0 % |
| Pouches | 200 | 194 (188 used, 6 damaged) | closing 306, variance −3 % (not flagged) |
| Cartons | 10 | 9 | closing 21, variance −10 % (flagged) |
| Packets | 200 expected | 188 good | finished goods 50 + 188 = 238, yield −6 % (flagged) |

The cartons variance is flagged by the formula. The brief did not list it, so review it against the tolerance.
Cost per good packet = (labour + gas and power) / good output = 1250 / 188 = 6.6489.

## Reports and history

- `GET /api/production-runs` lists runs, with filters for product, status, date range and flagged-only.
- `GET /api/production-runs/report?from=&to=&productId=` totals completed runs by product: yield, expenses per good unit,
  planned against actual and damaged for every material, and the flagged runs.
- `GET/PUT /api/production-settings` reads and changes the tolerances (changes are admin-only and audited).

## Limits

- Expenses are recorded on the run but do not post to a cost or ledger account, because the system has no accounting
  module yet.
- Batch count is in BOM batches, not finished units. It can be fractional, for example 0.5 of a batch, to three decimals.
- Tolerances are global. They are not set per product.
- The planned consumption includes the BOM wastage allowance. A run's "wastage" is the damaged quantity posted per material.
