import { useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import { formatDate, formatQuantity, todayIso } from '../../utils/format';
import { ROLES } from '../../config/roles';
import {
  EmptyRow, Field, Td, Th, buttonPrimary, buttonSecondary, inputClass, rowsOf, useBanner, useLoader,
} from './common';

/** Dispatches of finished goods. Each dispatch ships against an invoice line. Stock is checked and posted on save. */
export default function DispatchesPage() {
  const { hasAnyRole } = useAuth();
  const canWrite = hasAnyRole([ROLES.ADMIN, ROLES.PRODUCTION]);
  const [showForm, setShowForm] = useState(false);
  const banner = useBanner();

  const dispatches = useLoader(async () => (await apiClient.get('/dispatches', { params: { size: 100 } })).data, []);
  const rows = rowsOf(dispatches.data);

  return (
    <section className="space-y-6">
      <PageHeader
        title="Dispatches"
        description="Ship finished goods against invoices. A dispatch cannot exceed the open quantity on an invoice line or the stock on hand. Partial dispatch is allowed."
      />

      {banner.view}
      {dispatches.error && <Alert tone="error">{dispatches.error}</Alert>}

      {canWrite && !showForm && (
        <button type="button" className={buttonPrimary} onClick={() => setShowForm(true)}>New dispatch</button>
      )}

      {canWrite && showForm && (
        <DispatchForm
          onCancel={() => setShowForm(false)}
          onSaved={(dispatchNo) => {
            setShowForm(false);
            banner.succeed(`${dispatchNo} dispatched. Stock updated.`);
            dispatches.reload();
          }}
        />
      )}

      {dispatches.loading && <Spinner label="Loading dispatches" />}

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Dispatch</Th>
              <Th>Invoice</Th>
              <Th>Order</Th>
              <Th>Date</Th>
              <Th>Vehicle</Th>
              <Th>Lines</Th>
              <Th>Status</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {rows.length === 0 && !dispatches.loading && <EmptyRow colSpan={7} text="No dispatches yet." />}
            {rows.map((row) => (
              <tr key={row.id} className="hover:bg-stone-50/70">
                <Td>{row.dispatchNo}</Td>
                <Td>{row.invoiceNo ?? '—'}</Td>
                <Td>{row.orderNo ?? '—'}</Td>
                <Td>{formatDate(row.dispatchDate)}</Td>
                <Td>{row.vehicleNo ?? '—'}</Td>
                <Td>{row.items.map((line) => `${line.productSku} × ${formatQuantity(line.quantity)} ${line.unitCode}`).join(', ')}</Td>
                <Td><StatusBadge status={row.status} /></Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function DispatchForm({ onCancel, onSaved }) {
  const [invoices, setInvoices] = useState({ loading: true, rows: [], error: '' });
  const [invoiceId, setInvoiceId] = useState('');
  const [lines, setLines] = useState({ loading: false, rows: [], error: '' });
  const [quantities, setQuantities] = useState({});
  const [header, setHeader] = useState({ dispatchDate: todayIso(), vehicleNo: '', transporter: '' });
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let active = true;
    apiClient.get('/dispatches/open-invoices')
      .then(({ data }) => active && setInvoices({ loading: false, rows: rowsOf(data), error: '' }))
      .catch((error) => active && setInvoices({ loading: false, rows: [], error: toApiError(error).message }));
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    setQuantities({});
    setMessage('');
    if (!invoiceId) {
      setLines({ loading: false, rows: [], error: '' });
      return undefined;
    }
    let active = true;
    setLines({ loading: true, rows: [], error: '' });
    apiClient.get('/dispatches/remaining', { params: { invoiceId } })
      .then(({ data }) => active && setLines({ loading: false, rows: data, error: '' }))
      .catch((error) => active && setLines({ loading: false, rows: [], error: toApiError(error).message }));
    return () => {
      active = false;
    };
  }, [invoiceId]);

  const submit = async (event) => {
    event.preventDefault();
    if (!invoiceId) {
      setMessage('Choose an invoice.');
      return;
    }
    const over = lines.rows.find((line) => Number(quantities[line.invoiceItemId] || 0) > Number(line.remainingQuantity));
    if (over) {
      setMessage(`${over.productSku}: the open quantity is ${formatQuantity(over.remainingQuantity)}.`);
      return;
    }
    const items = lines.rows
      .filter((line) => Number(quantities[line.invoiceItemId]) > 0)
      .map((line) => ({ invoiceItemId: line.invoiceItemId, quantity: Number(quantities[line.invoiceItemId]) }));
    if (items.length === 0) {
      setMessage('Enter a quantity for at least one line.');
      return;
    }

    setSaving(true);
    setMessage('');
    try {
      const { data } = await apiClient.post('/dispatches', {
        invoiceId: Number(invoiceId),
        dispatchDate: header.dispatchDate,
        vehicleNo: header.vehicleNo.trim() || null,
        transporter: header.transporter.trim() || null,
        items,
      });
      onSaved(data.dispatchNo);
    } catch (error) {
      setMessage(toApiError(error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="space-y-5 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      <h2 className="text-base font-semibold text-stone-900">New dispatch</h2>
      {invoices.error && <Alert tone="error">{invoices.error}</Alert>}
      {message && <Alert tone="error">{message}</Alert>}
      {!invoices.loading && invoices.rows.length === 0 && !invoices.error && (
        <p className="text-sm text-stone-500">No invoice has goods waiting to ship. Issue an invoice from an approved order first.</p>
      )}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Field label="Invoice">
          <select className={inputClass} value={invoiceId} disabled={invoices.loading} onChange={(e) => setInvoiceId(e.target.value)}>
            <option value="">{invoices.loading ? 'Loading…' : 'Select an invoice…'}</option>
            {invoices.rows.map((inv) => (
              <option key={inv.invoiceId} value={inv.invoiceId}>
                {inv.invoiceNo} – {inv.customerName} ({formatQuantity(inv.remainingQuantity)} to ship)
              </option>
            ))}
          </select>
        </Field>
        <Field label="Dispatch date">
          <input type="date" className={inputClass} value={header.dispatchDate} onChange={(e) => setHeader({ ...header, dispatchDate: e.target.value })} />
        </Field>
        <Field label="Vehicle no.">
          <input className={inputClass} maxLength={20} value={header.vehicleNo} onChange={(e) => setHeader({ ...header, vehicleNo: e.target.value })} />
        </Field>
        <Field label="Transporter">
          <input className={inputClass} maxLength={100} value={header.transporter} onChange={(e) => setHeader({ ...header, transporter: e.target.value })} />
        </Field>
      </div>

      {lines.loading && <Spinner label="Loading invoice lines" />}
      {lines.error && <Alert tone="error">{lines.error}</Alert>}

      {lines.rows.length > 0 && (
        <div className="overflow-x-auto rounded-lg border border-stone-200">
          <table className="min-w-full divide-y divide-stone-200 text-sm">
            <thead className="bg-stone-50">
              <tr>
                <Th>Product</Th>
                <Th align="right">Invoiced</Th>
                <Th align="right">Credited</Th>
                <Th align="right">Dispatched</Th>
                <Th align="right">Open</Th>
                <Th align="right">Dispatch now</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {lines.rows.map((line) => (
                <tr key={line.invoiceItemId}>
                  <Td>{line.productSku} – {line.productName}</Td>
                  <Td align="right">{formatQuantity(line.invoicedQuantity)} {line.unitCode}</Td>
                  <Td align="right">{formatQuantity(line.creditedQuantity)}</Td>
                  <Td align="right">{formatQuantity(line.dispatchedQuantity)}</Td>
                  <Td align="right">{formatQuantity(line.remainingQuantity)}</Td>
                  <Td align="right">
                    <input
                      type="number"
                      min="0"
                      max={line.remainingQuantity}
                      step="0.001"
                      disabled={Number(line.remainingQuantity) <= 0}
                      value={quantities[line.invoiceItemId] ?? ''}
                      onChange={(e) => setQuantities({ ...quantities, [line.invoiceItemId]: e.target.value })}
                      className={`${inputClass} w-32 text-right`}
                    />
                  </Td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <div className="flex justify-end gap-2">
        <button type="button" className={buttonSecondary} onClick={onCancel} disabled={saving}>Cancel</button>
        <button type="submit" className={buttonPrimary} disabled={saving || lines.rows.length === 0}>
          {saving ? 'Dispatching…' : 'Dispatch'}
        </button>
      </div>
    </form>
  );
}
