# NEXORA ERP: Eight-Minute Demo Script

Target length: 8 minutes maximum. Record at 1080p. Narrate in plain sentences. Show each screen for the time shown.

## Before you record

Complete these steps on a database that has been through the setup in the [README](../README.md#installation).

1. Backend running on `http://localhost:8080`. Frontend running on `http://localhost:5173`.
2. Demo accounts exist: `admin`, `salesman`, `production`, `auditor`, `owner`. The password is the value of `SEED_USER_PASSWORD`.
3. Create the second salesman. Sign in as `admin`, open **User accounts**, and create `salesman2` with role SALESMAN.
4. Create Distributor B. Sign in as `admin`, open **Customers**, and add a customer named "Distributor B", type DISTRIBUTOR,
   state Karnataka, state code 29, with a GSTIN that starts with `29`. This customer is needed for the shortage step.
5. **Confirm the opening stock before recording.** The seeded opening balances differ from the brief. Read
   [benchmark-results.md section 3](benchmark-results.md#3-differences-and-why-they-occur). If you have not changed the seed,
   the stock figures on screen will not match the script. Say so in the video, or align the seed first.
6. Open a second browser profile or private window for each role, so you can switch users without signing out.

## Timeline

| Time | Segment | Signed in as |
|------|---------|--------------|
| 0:00 to 0:30 | Introduction and the business problem | none |
| 0:30 to 1:15 | Create Retailer A's order | `salesman` |
| 1:15 to 2:00 | Verify and approve, then generate the GST invoice | `admin` |
| 2:00 to 2:40 | Dispatch the order | `admin` |
| 2:40 to 3:30 | BOM and production run | `production` |
| 3:30 to 4:30 | Stock and production variance | `production` |
| 4:30 to 5:15 | Record the ₹4,000 payment | `admin` |
| 5:15 to 6:00 | Distributor B shortage | `salesman2`, then `admin` |
| 6:00 to 7:00 | Monthly reports and exports | `auditor` |
| 7:00 to 7:45 | Audit trail | `auditor` |
| 7:45 to 8:00 | Close | none |

## Script

### 0:00 to 0:30. Introduction

"NEXORA ERP runs a small murukku and snacks maker from one system. Sales orders, GST invoices, stock, production costing
and audit reports all use the same data. This demo follows the NIT benchmark from purchase to monthly report."

Show the sign-in page. Sign in as `salesman`.

### 0:30 to 1:15. Retailer A's order (`salesman`)

1. Open **New order**.
2. Choose **Kaveri Supermarket** (a Tamil Nadu retailer).
3. Add **Murukku (Thenkuzhal) 200 g**, quantity **150**.
4. Point out the price, the GST rate (5%), and the stock check.
5. Submit the order.

Say: "The order is submitted. Stock is not reserved until the admin approves it."

Expected: the brief's total is ₹7,875.00, which assumes ₹50 per packet. The seeded product price is ₹95 per packet, so the
seeded order total will be different. Read the figure from the screen and explain the difference (benchmark results, section 3).

### 1:15 to 2:00. Approval and GST invoice (`admin`)

1. Sign out. Sign in as `admin`.
2. Open **Incoming orders** and open the order from Kaveri Supermarket.
3. Point out the availability check. Approve the order.
4. Open **Invoices** and issue an invoice from the approved order.
5. Open the invoice. Point out CGST and SGST, and the invoice number format.

Expected at ₹50 per packet (brief): taxable value ₹7,500.00. CGST ₹187.50. SGST ₹187.50. IGST ₹0. Total ₹7,875.00.
At the seeded ₹95 price, the figures scale with the taxable value.

Say: "Kaveri is in Tamil Nadu, so the tax splits into CGST and SGST. An out-of-state customer would get IGST instead."

### 2:00 to 2:40. Dispatch (`admin`)

1. Open **Dispatches**, or the invoice, and create a dispatch for 150 packets.
2. Show the dispatch record and the order status.

Say: "Dispatch reduces finished goods once, against the invoice. A second dispatch beyond the invoice quantity is refused."

Expected: finished goods fall to 88 packets, if the opening balance was 50 and the run produced 188.

### 2:40 to 3:30. BOM and production run (`production`)

1. Sign out. Sign in as `production`.
2. Show the active BOM for **Murukku (Thenkuzhal) 200 g**. Point out the planned quantities for flour, oil, spice, pouches and cartons.
3. Open **Production runs** and create a run from that BOM. Enter the batch count.
4. Show the planned quantities and expected output.

Say: "The planned quantities come from the BOM, with the wastage allowance added. Nothing is consumed until the run completes."

Note: the seeded Murukku BOM has a batch output of 400, not 200. Use 0.5 batches to produce the brief's 200 packets, or say so in the video.

### 3:30 to 4:30. Stock and production variance (`production`)

1. Complete the run. Enter **188 good packets**, labour ₹1,200, and gas and power ₹600.
2. Enter the actual quantities: flour 40 kg, oil 10.5 L, spice 1.2 kg, pouches 194 (of which 6 damaged), cartons 9.
3. Show the **Production report** with the yield variance and the oil consumption variance, both flagged.
4. Open **Stock summary** and show the balances.
5. Show the run's cost and cost per packet.

Expected: yield −6.00%. Oil +5.00%. Total run cost ₹5,855.00. Cost per packet ₹31.14 (₹31.1436).

Say: "Yield and oil use are outside tolerance, so the system flags them. Every stock change is a ledger row. Nothing is typed in as a balance."

### 4:30 to 5:15. Payment (`admin`)

1. Sign out. Sign in as `admin`.
2. Open **Payments** and record ₹4,000 from Kaveri Supermarket, allocated to the invoice.
3. Open **Receivables** and show the outstanding balance.

Expected: outstanding ₹3,875.00, status partially paid.

Say: "The payment is allocated to the invoice. An overpayment is refused, so receivables cannot go negative."

### 5:15 to 6:00. Distributor B shortage (`salesman2`, then `admin`)

1. Sign out. Sign in as `salesman2`.
2. Create an order for **Distributor B**, 120 packets, and submit it.
3. Sign out. Sign in as `admin`.
4. Open **Incoming orders** and open Distributor B's order.
5. Point out the availability check: 88 available, 120 ordered, **32 short**.
6. Try to approve. Show that approval is refused.

Say: "The system will not promise stock it does not have. The order waits until production or stock covers the 32 packets."

### 6:00 to 7:00. Monthly reports (`auditor`)

1. Sign out. Sign in as `auditor`.
2. Open **Reports**. Choose the current month.
3. Open the GST sales register. Show the invoice total, the taxable value and the CGST and SGST.
4. Open the GSTR-3B summary. Say it is informational and that nothing is filed.
5. Export one report to Excel and one to PDF.

Say: "Auditors can read every report, but they cannot change anything. Exports come from the same figures on screen."

### 7:00 to 7:45. Audit trail (`auditor`)

1. Open **Audit trail**.
2. Filter to the invoice or the production run.
3. Show the before and after values on a changed record.

Say: "Every change is recorded with who made it and what changed. These rows cannot be edited or deleted."

### 7:45 to 8:00. Close

"The benchmark ran end to end. Every figure in the brief is checked by an automated test, and the test is in the repository.
The application is set up to run locally. Hosting is documented but not yet deployed."

## Checklist of figures to show

| Figure | Brief | Source on screen |
|--------|-------|------------------|
| Invoice total | ₹7,875.00 | Invoice |
| CGST / SGST | ₹187.50 each | Invoice, GST register |
| Finished goods after dispatch | 88 | Stock summary |
| Yield variance | −6% | Production report |
| Oil variance | +5% | Production report |
| Outstanding | ₹3,875.00 | Receivables |
| Distributor B shortage | 32 | Incoming orders |
| Cost per packet | ₹31.14 | Costing |

Any figure that differs on screen must be explained in the video.
