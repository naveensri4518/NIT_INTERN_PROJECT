import { useState } from 'react';
import apiClient from '../../services/apiClient';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDate, formatMoney } from '../../utils/format';
import { EmptyRow, Td, Th, buttonSecondary, cardClass, useLoader } from '../inventory/common';

/** What each customer owes, what is overdue, and any advance held. A customer statement lists every entry. */
export default function ReceivablesPage() {
  const [selectedId, setSelectedId] = useState(null);
  const summary = useLoader(async () => (await apiClient.get('/receivables')).data, []);
  const data = summary.data;

  return (
    <section className="space-y-6">
      <PageHeader
        title="Receivables"
        description="Outstanding amounts per customer, from live invoices, credit notes and active payments."
      />

      {summary.error && <Alert tone="error">{summary.error}</Alert>}
      {summary.loading && <Spinner label="Loading receivables" />}

      {data && (
        <>
          <div className="grid gap-4 sm:grid-cols-3">
            <Stat label="Total outstanding" value={formatMoney(data.totalOutstanding)} />
            <Stat label="Overdue" value={formatMoney(data.totalOverdue)} tone="warn" />
            <Stat label="Advance held" value={formatMoney(data.totalAdvance)} />
          </div>

          <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Customer</Th>
                  <Th>State</Th>
                  <Th align="right">Open invoices</Th>
                  <Th align="right">Invoiced</Th>
                  <Th align="right">Credited</Th>
                  <Th align="right">Paid</Th>
                  <Th align="right">Outstanding</Th>
                  <Th align="right">Overdue</Th>
                  <Th align="right">Advance</Th>
                  <Th>Last payment</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {data.customers.length === 0 && <EmptyRow colSpan={10} text="No invoices yet." />}
                {data.customers.map((row) => (
                  <tr key={row.customerId} className={`hover:bg-stone-50/70 ${selectedId === row.customerId ? 'bg-orange-50/60' : ''}`}>
                    <Td>
                      <button type="button" className="font-medium text-orange-800 hover:underline" onClick={() => setSelectedId(row.customerId)}>
                        {row.customerName}
                      </button>
                    </Td>
                    <Td>{row.stateName ?? '—'}</Td>
                    <Td align="right">{row.openInvoices}</Td>
                    <Td align="right">{formatMoney(row.invoiced)}</Td>
                    <Td align="right">{formatMoney(row.credited)}</Td>
                    <Td align="right">{formatMoney(row.paid)}</Td>
                    <Td align="right">{formatMoney(row.outstanding)}</Td>
                    <Td align="right">{formatMoney(row.overdue)}</Td>
                    <Td align="right">{formatMoney(row.advance)}</Td>
                    <Td>{formatDate(row.lastPaymentDate)}</Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}

      {selectedId && (
        <Statement key={selectedId} customerId={selectedId} onClose={() => setSelectedId(null)} />
      )}
    </section>
  );
}

function Statement({ customerId, onClose }) {
  const statement = useLoader(
    async () => (await apiClient.get(`/receivables/customers/${customerId}/statement`)).data,
    [customerId],
  );
  const data = statement.data;

  return (
    <article className={`${cardClass} space-y-4`}>
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-stone-900">Statement{data ? ` – ${data.customerName}` : ''}</h2>
          {data && (
            <p className="mt-1 text-sm text-stone-600">
              Closing balance {formatMoney(data.closingBalance)}
              {Number(data.closingBalance) < 0 ? ' (advance held)' : ''}
            </p>
          )}
        </div>
        <button type="button" className={buttonSecondary} onClick={onClose}>Close statement</button>
      </div>

      {statement.loading && <Spinner label="Loading statement" />}
      {statement.error && <Alert tone="error">{statement.error}</Alert>}

      {data && (
        <div className="overflow-x-auto rounded-lg border border-stone-200">
          <table className="min-w-full divide-y divide-stone-200 text-sm">
            <thead className="bg-stone-50">
              <tr>
                <Th>Date</Th>
                <Th>Type</Th>
                <Th>Reference</Th>
                <Th>Description</Th>
                <Th align="right">Debit</Th>
                <Th align="right">Credit</Th>
                <Th align="right">Balance</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {data.rows.length === 0 && <EmptyRow colSpan={7} text="No entries for this customer." />}
              {data.rows.map((row, index) => (
                <tr key={`${row.reference}-${index}`}>
                  <Td>{formatDate(row.date)}</Td>
                  <Td>{row.type}</Td>
                  <Td>{row.reference}</Td>
                  <Td>{row.description}</Td>
                  <Td align="right">{row.debit ? formatMoney(row.debit) : '—'}</Td>
                  <Td align="right">{row.credit ? formatMoney(row.credit) : '—'}</Td>
                  <Td align="right">{formatMoney(row.balance)}</Td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </article>
  );
}

function Stat({ label, value, tone }) {
  return (
    <div className={`${cardClass} ${tone === 'warn' ? 'border-rose-200' : ''}`}>
      <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">{label}</p>
      <p className={`mt-2 text-2xl font-semibold ${tone === 'warn' ? 'text-rose-700' : 'text-stone-900'}`}>{value}</p>
    </div>
  );
}
