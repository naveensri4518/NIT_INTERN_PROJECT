# NEXORA ERP: Integration and QA Report

## Test results (executed)

| Suite | Command | Result |
|---|---|---|
| Backend (Spring Boot, JUnit) | `.\mvnw.cmd -B test` | 156 run, 0 failures, 0 errors, 0 skipped. BUILD SUCCESS |
| Frontend (Vitest) | `npx vitest run` | 4 files, 19 tests, all passed |
| Frontend production build | `npm run build` | Built successfully. One chunk-size warning (bundle over 500 kB), not an error |

The backend count includes the NIT benchmark test (`NitEndToEndBenchmarkTest`, 9 steps), input validation tests (`InputValidationQaTest`), and concurrency and integrity tests (`ConcurrencyAndIntegrityTest`).

## NIT benchmark

`NitEndToEndBenchmarkTest` runs the nine steps of the brief against a real MySQL database and checks the expected figures: flour 120 kg, oil 19.5 L, pouches 306, cartons 21, finished goods 238 after production and 88 after the Retailer A dispatch, yield −6%, oil +5%, taxable ₹7,500, CGST ₹187.50, SGST ₹187.50, invoice ₹7,875, outstanding ₹3,875 after the ₹4,000 payment, and the Distributor B shortage of 32 packets.

The brief does not state opening balances. The test sets them as: flour 100 kg at ₹42/kg, oil 30 L at ₹140, spice 10 kg at ₹200, pouches 500 at ₹2.50, cartons 30 at ₹15, finished goods 50 packets. These values are implied by the expected figures. Confirm them before using the test as an acceptance record.

## Fixes made in this pass

- **Deadlock on parallel invoice issue** (`DocumentNumbering`). The counter row was inserted inside the caller's transaction, which caused gap-lock and lock-upgrade deadlocks under parallel requests (HTTP 500). The counter row now commits in its own transaction (`REQUIRES_NEW`, `INSERT IGNORE`) before the caller's `SELECT ... FOR UPDATE`.
- **Frontend format helpers** (`utils/format.js`). Missing values (null, undefined, blank) now show as a dash. They previously showed as ₹0.00 or 0%.
- **Frontend test setup.** Dashboard tests now clean up between cases and wrap the landing page in a router.

## Checks passed

- Endpoint contract: all 82 literal `apiClient` calls in the frontend match a backend mapping. The dynamic master-data endpoints in `config/masterModules.js` (customers, suppliers, products, product categories, units, raw and packaging materials, price lists, BOMs) also match backend controllers.
- Rollbacks: failed dispatch, overpayment, insufficient carton production, and double completion post nothing and leave the run in its prior state.
- Concurrency: parallel invoice issue, parallel run completion (posts once), and first-of-year invoice numbering all hold.
- Database invariants: no negative balances, unique invoice numbers, totals add up, payments not over-allocated, production issues match the ledger.

## Open items

- **Validation runs before authorization.** A user without the required role who sends an incomplete request gets 400, not 403. Valid requests from unauthorized users are blocked. Not changed.
- **Mojibake.** `StatusBadge.jsx` and `CreateOrderPage.jsx` contain garbled characters (`â€”`, `Â·`) where an em dash and a middle dot should be. Not fixed.
- **Migrations on the dev database.** V9 was applied to the dev database earlier. V10 and V11 were recorded as pending at that time. This was not re-checked in this pass. They apply on the next backend start.
- **Role landing pages.** Sales and production users see the module list, not the owner dashboard. This is intentional.
- **Git.** Nothing is committed.
