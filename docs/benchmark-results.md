# NIT Benchmark Results

This report compares the expected results from the NIT brief with the results the system produced. The
actual figures come from `NitEndToEndBenchmarkTest`, which drives the running application through its HTTP API
and reads each figure from the response. The test fails if any figure differs from the expected value.

## 1. How the results were produced

| Item | Detail |
|------|--------|
| Test class | `backend/src/test/java/com/nexora/integration/NitEndToEndBenchmarkTest.java` |
| Command | `.\mvnw.cmd -B test "-Dtest=NitEndToEndBenchmarkTest"` from `backend/` |
| Latest run | 25 November 2026, 1 test, 0 failures, 0 errors (BUILD SUCCESS) |
| Full backend suite | 156 tests, 0 failures (run earlier in this QA pass) |
| Database | MySQL 8, separate test database `nexora_erp_test`, empty at start of the run |
| Interface | Public REST API with a signed-in session per role, not direct database writes |

## 2. Expected and actual results

Every row below is asserted in the test. "Actual" is the value the API returned, which matched the expected value.

### Purchase, stock and production

| # | Measure | Expected (brief) | Actual | Notes |
|---|---------|------------------|--------|-------|
| 1 | Purchase: 60 kg flour at ₹45/kg, taxable value | ₹2,700.00 | ₹2,700.00 | Step 1 |
| 2 | Flour on hand after the goods receipt | not stated | 160 kg | 100 kg opening plus 60 kg received |
| 3 | Expected output of the run (200 g Murukku batch) | 200 packets | 200 packets | Step 2 |
| 4 | Flour balance after production | 120 kg | 120 kg | 160 minus 40 issued |
| 5 | Oil balance after production | 19.5 L | 19.5 L | 30 L opening minus 10.5 L issued |
| 6 | Pouches balance after production | 306 | 306 | 500 opening minus 194 used (188 good, 6 damaged) |
| 7 | Cartons balance after production | 21 | 21 | 30 opening minus 9 used |
| 8 | Finished goods after production | 238 packets | 238 packets | 50 opening plus 188 good |
| 9 | Yield variance | −6% | −6.00% | (188 − 200) ÷ 200. Flagged |
| 10 | Oil consumption variance | +5% | +5.00% | (10.5 − 10) ÷ 10. Flagged |
| 11 | Flour consumption variance | not stated | 0.00% | 40 kg issued against 40 kg planned |

### Production costing

| # | Measure | Expected | Actual | Derivation |
|---|---------|----------|--------|------------|
| 12 | Raw material cost | not stated | ₹3,435.00 | Flour 40 × ₹43.125 = 1,725.00. Oil 10.5 × ₹140 = 1,470.00. Spice 1.2 × ₹200 = 240.00 |
| 13 | Packaging cost | not stated | ₹620.00 | Pouches 194 × ₹2.50 = 485.00. Cartons 9 × ₹15 = 135.00 |
| 14 | Labour | ₹1,200 | ₹1,200.00 | Recorded at completion |
| 15 | Gas and power | ₹600 | ₹600.00 | Recorded as `gasPowerExpense` at completion |
| 16 | Total run cost | not stated | ₹5,855.00 | 3,435 + 620 + 1,200 + 600 |
| 17 | Cost per packet | not stated | ₹31.1436 | 5,855 ÷ 188 good packets, rounded to 4 decimal places |

The flour rate of ₹43.125 is the weighted average of 100 kg at ₹42 and 60 kg at ₹45:
(100 × 42 + 60 × 45) ÷ 160 = 43.125.

### Sales, GST and dispatch

| # | Measure | Expected | Actual | Notes |
|---|---------|----------|--------|-------|
| 18 | Retailer A order, 150 packets, grand total | ₹7,875.00 | ₹7,875.00 | Step 4. Price ₹50 per packet (see section 4) |
| 19 | Invoice status after issue | ISSUED | ISSUED | Step 5 |
| 20 | Taxable value | ₹7,500.00 | ₹7,500.00 | 150 × ₹50 |
| 21 | CGST (2.5%) | ₹187.50 | ₹187.50 | Retailer A is in Tamil Nadu (state code 33) |
| 22 | SGST (2.5%) | ₹187.50 | ₹187.50 | |
| 23 | IGST | ₹0 | ₹0.00 | In-state supply |
| 24 | Invoice total | ₹7,875.00 | ₹7,875.00 | Also the outstanding amount at issue |
| 25 | Invoice number format | not stated | `INV/{FY}/{0000}` | Financial year April to March. The test checks the pattern |
| 26 | Finished goods after dispatch of 150 packets | 88 packets | 88 packets | Step 5 |
| 27 | Sales order status after dispatch | DISPATCHED | DISPATCHED | |

### Distributor B shortage

| # | Measure | Expected | Actual | Notes |
|---|---------|----------|--------|-------|
| 28 | Packets ordered by Distributor B (Karnataka) | 120 | 120 | Step 6 |
| 29 | Packets available | 88 | 88 | |
| 30 | Shortage | 32 | 32 | Order not approved. Approval returns HTTP 422 |
| 31 | Order status after the refused approval | SUBMITTED | SUBMITTED | |

### Payment and receivables

| # | Measure | Expected | Actual | Notes |
|---|---------|----------|--------|-------|
| 32 | Payment received from Retailer A | ₹4,000.00 | ₹4,000.00 | Step 7 |
| 33 | Outstanding after payment | ₹3,875.00 | ₹3,875.00 | Invoice status PARTIALLY_PAID |
| 34 | Overpayment of ₹10,000 against a ₹3,875 balance | refused | HTTP 422 | Payment not posted |

### Reports and exports

| # | Measure | Expected | Actual | Notes |
|---|---------|----------|--------|-------|
| 35 | GST sales register, invoice total | ₹7,875.00 | ₹7,875.00 | Step 9 (monthly reports) |
| 36 | GST sales register, taxable value | ₹7,500.00 | ₹7,500.00 | |
| 37 | GST sales register, CGST and SGST | ₹187.50 each | ₹187.50 each | |
| 38 | Credit notes in the period | ₹0 | ₹0.00 | |
| 39 | GSTR-3B table 3.1(a) taxable value | ₹7,500.00 | ₹7,500.00 | Informational, not filed |
| 40 | GSTR-3B tax total | ₹375.00 | ₹375.00 | CGST and SGST together |
| 41 | Outstanding receivables | ₹3,875.00 | ₹3,875.00 | |
| 42 | Collections in the period | ₹4,000.00 | ₹4,000.00 | Received and applied |
| 43 | Yield report, expected and good output | 200 and 188 | 200 and 188 | |
| 44 | Cost per packet report, total run cost | ₹5,855.00 | ₹5,855.00 | |
| 45 | Excel export holds the invoice total and CGST | 7,875 and 187.5 | present | Checked by reading the workbook |
| 46 | PDF export | valid PDF | starts with `%PDF`, over 1,000 bytes | |
| 47 | CSV export holds the invoice total | 7875 | present | |

### Controls

| # | Control | Expected | Actual |
|---|---------|----------|--------|
| 48 | Salesman approves an order | 403 | 403 |
| 49 | Production user issues an invoice | 403 | 403 |
| 50 | Auditor dispatches goods | 403 | 403 |
| 51 | Second dispatch beyond the invoice quantity | refused | HTTP 422, no stock change |
| 52 | Completing a run with insufficient carton stock | refused | HTTP 422. Run stays PLANNED, no ledger rows |
| 53 | Completing a run twice | refused | HTTP 422, no double posting |
| 54 | Second invoice for the same order | refused | HTTP 409 |
| 55 | Second invoice numbered in sequence | next sequence number | next sequence number |

## 3. Differences and why they occur

**Difference A. Opening balances are not in the brief.** The expected balances cannot be reached without opening stock.
For example, flour ends at 120 kg only if 100 kg was on hand before the purchase. The test sets these values as
opening stock:

| Item | Opening used in the test | How it was derived |
|------|--------------------------|--------------------|
| Flour | 100 kg at ₹42/kg | 160 − 40 = 120 |
| Oil | 30 L at ₹140/L | 30 − 10.5 = 19.5 |
| Spice mix | 10 kg at ₹200/kg | 10 − 1.2 |
| Pouches | 500 at ₹2.50 | 500 − 194 = 306 |
| Cartons | 30 at ₹15 | 30 − 9 = 21 |
| Finished goods | 50 packets | 50 + 188 = 238 |

The opening rates are also assumptions. The weighted average of flour (₹43.125) follows from them.

**Difference B. Pouch use is 194, not 200.** The BOM plans 200 pouches. The run used 194: 188 packets were good and 6
pouches were damaged. The brief's "6 damaged pouches" is recorded as a `PRODUCTION_WASTAGE` ledger row. The 6 are part of
the 194 issued, not an extra 6. The pouch consumption variance is −3.00%. Carton use was 9 against a plan of 10, a
−10.00% variance. The brief does not state these variances.

**Difference C. Retailer A's price is inferred.** The brief gives the taxable value (₹7,500) but not the unit price. The
test uses ₹50 per packet, because 150 × 50 = 7,500. The seeded Murukku (Thenkuzhal) 200 g product has a selling price of
₹95 per packet in `database/seed/master_data.sql`. Confirm the price list before quoting totals.

**Difference D. The GST rate is inferred.** CGST of ₹187.50 and SGST of ₹187.50 on ₹7,500 give a total rate of 5%. The
system rate for Murukku in the test is 5%, split 2.5% CGST and 2.5% SGST.

**Difference E. Cost per packet has no expected value in the brief.** The result 31.1436 follows from the stated costs
and 188 good packets. The rounding rule is 4 decimal places.

**Difference F. The demo seed does not match the tested scenario.** `DemoDataSeeder` loads its own opening stock, and the
seeded master data is a wider catalogue than the brief. A demo run on the seeded database will not show 120 kg of flour.
The comparison:

| Item | Tested scenario (this report) | Seeded demo data (`DemoDataSeeder`) |
|------|-------------------------------|-------------------------------------|
| Flour | 100 kg | Rice flour 300 kg (`RM-RICE-FLOUR`) |
| Oil | 30 L | Palm oil 1,800 L (`RM-PALM-OIL`) |
| Spice | 10 kg | Chilli powder 48 kg (`RM-CHILLI`) |
| Pouches | 500 | 3,000 (150 g), 4,000 (200 g), 2,500 (250 g) |
| Cartons | 30 | 600 (`PK-CARTON-12`) |
| Finished goods | 50 | 0 |
| Murukku BOM batch output | 200 packets | 400 packets (`MUR-THN-200`) |
| Retailer | Created in the test | Seeded customers are all in Tamil Nadu, so Distributor B (Karnataka) must be created |
| Salesmen | Two created in the test | One seeded (`salesman`). A second must be created |

**Open decision.** To make the demo reproduce the brief's figures, either change the seeded opening balances and BOM to
the tested values, or accept the seeded figures in the demo and quote them. This decision is not made in this report.

## 4. Things this report does not verify

- **Browser behaviour.** The benchmark drives the API, not the screens. The frontend has 19 unit tests, and the build
  succeeds. No automated browser run covered the demo steps.
- **Seeded data.** The benchmark test does not run against the seeded database. Section 3, difference F, applies.
- **Tolerances.** The yield and consumption tolerances used in the benchmark are set in the test. The brief does not
  give tolerance values.
- **Live deployment.** Nothing in this report has been tested on a hosted environment.

## 5. Reproducing the results

1. Create `nexora_erp_test` on the test MySQL server and set `TEST_DB_PASSWORD` and `JWT_SECRET`, as described in the
   [README](../README.md#running-the-tests).
2. From `backend/`, run `.\mvnw.cmd -B test "-Dtest=NitEndToEndBenchmarkTest"`.
3. A passing run means every row in section 2 matches. Check `backend\target\surefire-reports` for the report.
