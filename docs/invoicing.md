# GST invoicing, dispatch and payments

This document describes how invoices, credit notes, dispatches and payments behave in NEXORA ERP. The rules below are
enforced by the backend. The screens only call the API.

## Seller details

The seller name, GSTIN, address and state come from `app.company` in `backend/src/main/resources/application.yml`.
Set these environment variables before issuing real invoices:

| Variable | Meaning |
|---|---|
| `COMPANY_NAME` | Legal name printed on invoices |
| `COMPANY_GSTIN` | Seller GSTIN. The default is a placeholder and must be replaced. |
| `COMPANY_ADDRESS` | Registered address |
| `COMPANY_STATE_CODE` | Two-digit state code. Default `33` (Tamil Nadu). |
| `COMPANY_STATE_NAME` | State name |

Each invoice stores a copy of the seller and buyer details at the time it is issued. Changing a master record later does
not change a posted invoice. Invoices created before migration V9 have no seller copy.

## Invoice numbers

- Format: `INV/{financial year}/{4-digit sequence}`, for example `INV/2026-27/0001`.
- The financial year runs from 1 April to 31 March. `2026-27` covers 1 April 2026 to 31 March 2027.
- The next number is taken from the `document_sequences` table inside the same transaction that saves the invoice. The
  row is locked, so two invoices cannot share a number, and numbers have no gaps unless a transaction rolls back.
- Credit notes use `CN/{financial year}/{sequence}` and payments use `PAY/{financial year}/{sequence}`, from their own
  counters.
- A cancelled invoice keeps its number. The next invoice takes the following number.
- Invoices from before V9 keep their old numbers. They were renumbered only into the sequence table, not reformatted.

## Tax

- Each product line carries a GST rate, 5% in the benchmark.
- Taxable amount = quantity × rate, rounded to paise.
- Tax = taxable × GST rate ÷ 100, rounded half up to paise.
- Place of supply is the buyer's state code.
- Intra-state (buyer state equals `COMPANY_STATE_CODE`): CGST = tax ÷ 2 rounded to paise, SGST = tax − CGST, IGST = 0.
- Inter-state: IGST = tax, CGST and SGST = 0.

Benchmark, Retailer A, same state: 150 × ₹50 = ₹7,500. CGST ₹187.50, SGST ₹187.50, total ₹7,875.

## Cancellation and credit notes

Two correction paths exist. A posted invoice is never deleted.

- **Cancel** (admin): allowed only when the invoice has no payments, no credit notes and no active dispatches. A reason is
  required. The invoice is marked CANCELLED and keeps its number. The sales order goes back to APPROVED. Otherwise the
  API returns an error that points to a credit note.
- **Credit note** (admin): credits some or all quantity on invoice lines. Each line cannot be credited above its invoiced
  quantity minus what earlier credit notes already cover. Tax is reversed at the rate on the invoice line. The total
  cannot exceed the invoice's outstanding balance. Refunds are not supported, so a credit note cannot exceed what the
  customer still owes.

Goods that come back to stock are recorded with a sales return, separate from the credit note.

## Invoice status

| Status | Meaning |
|---|---|
| ISSUED | No payment or credit yet |
| PARTIALLY_PAID | Some payment or credit, outstanding above zero |
| PAID | Outstanding is zero or less |
| CANCELLED | Cancelled. Terminal. |

Outstanding = invoice total − credit notes − active payment allocations.

## Dispatch

- A dispatch is recorded against an invoice line, not directly against a sales order.
- Quantity per line cannot exceed remaining = invoiced − credited − already dispatched.
- Each line posts a SALES_DISPATCH movement through the stock ledger. If any line has too little stock, the whole dispatch
  is rolled back, so stock never goes negative.
- Partial dispatch is allowed. The order is PARTIALLY_DISPATCHED until every invoice line is fully shipped, then
  DISPATCHED.

## Payments

- A payment records the customer, amount, date, mode (CASH, UPI, NEFT, RTGS, CHEQUE or CARD), and an optional reference.
  Non-cash modes need a reference number.
- The payment is split across invoices as allocations. Each allocation is checked against that invoice's outstanding
  balance under a row lock. Overpayment is refused.
- Money not applied to an invoice can be kept as **advance** only when the payment is recorded with
  `keepRemainderAsAdvance = true`. Advance can be applied later to any open invoice of the same customer.
- A payment can be **voided** with a reason. The row stays on record, and its allocations stop counting toward invoice
  balances. Payments are never deleted.
- Receivables show, per customer, the open invoices, invoiced and credited amounts, paid, outstanding, overdue, and
  advance held. A statement lists every debit, credit and running balance.

## Access

| Action | Roles |
|---|---|
| Read invoices, payments, receivables | Admin, Auditor, Owner |
| Issue, cancel, credit note | Admin |
| Record payment, apply advance, void | Admin |
| Read dispatches and open invoices | Admin, Production, Auditor, Owner |
| Record dispatch | Admin, Production |

## Known limits

- The PDF prints amounts as plain numbers with Indian digit grouping, without the ₹ symbol.
- Refunds are not implemented. Money owed back to a customer must be handled outside the system.
- E-invoice (IRN) and e-way bill generation are not implemented.
- Legacy invoices have no seller snapshot. Their buyer details come from the customer master as it stands today.
