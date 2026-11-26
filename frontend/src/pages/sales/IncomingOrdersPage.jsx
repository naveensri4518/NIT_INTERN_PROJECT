import { useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import { ROLES } from '../../config/roles';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import { formatDate, formatMoney, formatQuantity } from '../../utils/format';
import {
  EmptyRow, Field, Td, Th, buttonPrimary, buttonSecondary, inputClass, rowsOf, useBanner, useLoader,
} from '../inventory/common';
import OrderDetailView from './OrderDetailView';

const STATUS_OPTIONS = [
  { value: 'SUBMITTED', label: 'Waiting for approval' },
  { value: 'APPROVED', label: 'Approved, not invoiced' },
  { value: 'INVOICED', label: 'Invoiced' },
  { value: 'PARTIALLY_DISPATCHED', label: 'Partly dispatched' },
  { value: 'DISPATCHED', label: 'Dispatched' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: '', label: 'All statuses' },
];

/**
 * Administrator's queue of incoming orders. Administrators verify the order, edit lines and prices, check finished
 * goods, then approve, reject, or move the order to invoicing. Other roles can read the queue.
 */
export default function IncomingOrdersPage() {
  const { hasAnyRole } = useAuth();
  const isAdmin = hasAnyRole([ROLES.ADMIN]);
  const [status, setStatus] = useState('SUBMITTED');
  const [selectedId, setSelectedId] = useState(null);
  const banner = useBanner();

  const queue = useLoader(async () => {
    const params = { size: 100 };
    if (status) params.status = status;
    return (await apiClient.get('/sales-orders', { params })).data;
  }, [status]);

  const selected = useLoader(async () => {
    if (!selectedId) return null;
    return (await apiClient.get(`/sales-orders/${selectedId}`)).data;
  }, [selectedId]);

  const availability = useLoader(async () => {
    if (!selectedId || !isAdmin) return null;
    return (await apiClient.get(`/sales-orders/${selectedId}/availability`)).data;
  }, [selectedId, isAdmin]);

  const refresh = () => {
    queue.reload();
    selected.reload();
    availability.reload();
  };

  const rows = rowsOf(queue.data);
  const order = selected.data;

  return (
    <section className="space-y-6">
      <PageHeader
        title="Incoming orders"
        description="Verify each submitted order, check finished-goods stock, then approve, reject, or move it to invoicing."
      />

      {banner.view}
      {queue.error && <Alert tone="error">{queue.error}</Alert>}

      <Field label="Show">
        <select className={`${inputClass} max-w-xs`} value={status} onChange={(e) => setStatus(e.target.value)}>
          {STATUS_OPTIONS.map((option) => <option key={option.value || 'all'} value={option.value}>{option.label}</option>)}
        </select>
      </Field>

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Order</Th>
              <Th>Customer</Th>
              <Th>Salesman</Th>
              <Th>Date</Th>
              <Th align="right">Total</Th>
              <Th>Status</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {rows.length === 0 && !queue.loading && <EmptyRow colSpan={6} text="No orders in this view." />}
            {queue.loading && <tr><td colSpan={6} className="px-4 py-4"><Spinner label="Loading orders" /></td></tr>}
            {rows.map((row) => (
              <tr
                key={row.id}
                onClick={() => setSelectedId(row.id)}
                className={`cursor-pointer hover:bg-stone-50 ${row.id === selectedId ? 'bg-orange-50' : ''}`}
              >
                <Td>{row.orderNo}</Td>
                <Td>{row.customerName}</Td>
                <Td>{row.createdBy}</Td>
                <Td>{formatDate(row.orderDate)}</Td>
                <Td align="right">{formatMoney(row.grandTotal)}</Td>
                <Td><StatusBadge status={row.status} /></Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {selected.loading && <Spinner label="Opening order" />}
      {selected.error && <Alert tone="error">{selected.error}</Alert>}

      {order && (
        <div className="space-y-6 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
          <OrderDetailView order={order} />
          {isAdmin && (
            <>
              {order.status === 'SUBMITTED' && (
                <EditLines order={order} onSaved={(message) => { banner.succeed(message); refresh(); }} onError={banner.fail} />
              )}
              {availability.data && <AvailabilityTable availability={availability.data} />}
              {availability.error && <Alert tone="error">{availability.error}</Alert>}
              {order.status === 'SUBMITTED' && (
                <ApprovalPanel
                  order={order}
                  sufficient={availability.data?.sufficient ?? true}
                  onDone={(message) => { banner.succeed(message); refresh(); }}
                  onError={banner.fail}
                />
              )}
              {order.status === 'APPROVED' && !order.invoiceNo && (
                <InvoicePanel order={order} onDone={(message) => { banner.succeed(message); refresh(); }} onError={banner.fail} />
              )}
            </>
          )}
        </div>
      )}
    </section>
  );
}

/** Quantities and prices of a submitted order. A changed price needs a reason. */
function EditLines({ order, onSaved, onError }) {
  const [lines, setLines] = useState(() => toEditable(order));
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');

  useEffect(() => setLines(toEditable(order)), [order]);

  const priceChanged = lines.some((line, i) => Number(line.unitPrice) !== Number(order.items[i]?.unitPrice));

  const save = async () => {
    setMessage('');
    if (lines.some((line) => !(Number(line.quantity) > 0))) return setMessage('Every line needs a quantity above zero.');
    if (priceChanged && !reason.trim()) return setMessage('Enter the reason for the price change.');
    setSaving(true);
    try {
      await apiClient.put(`/sales-orders/${order.id}/lines`, {
        lines: lines.map((line) => ({ productId: line.productId, quantity: Number(line.quantity), unitPrice: Number(line.unitPrice) })),
        reason: reason.trim() || null,
      });
      setReason('');
      onSaved('Order updated. The change is in the history.');
    } catch (error) {
      setMessage(toApiError(error).message);
      onError(toApiError(error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-3">
      <h3 className="text-sm font-semibold text-stone-800">Verify quantities and prices</h3>
      {message && <Alert tone="error">{message}</Alert>}
      <div className="grid gap-3 md:grid-cols-2">
        {lines.map((line, index) => (
          <div key={line.productId} className="grid grid-cols-[1fr_auto_auto] items-end gap-2 rounded-lg border border-stone-200 p-3">
            <p className="text-sm font-medium text-stone-900">{line.label}</p>
            <label className="text-xs text-stone-600">
              Qty
              <input type="number" min="0" step="0.001" value={line.quantity} onChange={(e) => setLines(update(lines, index, { quantity: e.target.value }))} className={`${inputClass} w-24`} />
            </label>
            <label className="text-xs text-stone-600">
              Price
              <input type="number" min="0" step="0.01" value={line.unitPrice} onChange={(e) => setLines(update(lines, index, { unitPrice: e.target.value }))} className={`${inputClass} w-24`} />
            </label>
          </div>
        ))}
      </div>
      <Field label={priceChanged ? 'Reason for the price change (required)' : 'Reason for the change (optional)'}>
        <input className={inputClass} maxLength={255} value={reason} onChange={(e) => setReason(e.target.value)} />
      </Field>
      <button type="button" onClick={save} disabled={saving} className={buttonSecondary}>
        {saving ? 'Saving…' : 'Save changes'}
      </button>
    </div>
  );
}

function AvailabilityTable({ availability }) {
  return (
    <div className="space-y-2">
      <h3 className="text-sm font-semibold text-stone-800">Finished-goods stock</h3>
      <div className="overflow-x-auto rounded-lg border border-stone-200">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Product</Th>
              <Th align="right">Requested</Th>
              <Th align="right">On hand</Th>
              <Th align="right">Held by other orders</Th>
              <Th align="right">Available</Th>
              <Th align="right">Shortage</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {availability.lines.map((line) => (
              <tr key={line.productId} className={Number(line.shortage) > 0 ? 'bg-rose-50' : ''}>
                <Td>{line.sku} – {line.productName}</Td>
                <Td align="right">{formatQuantity(line.requested)} {line.unitCode}</Td>
                <Td align="right">{formatQuantity(line.onHand)}</Td>
                <Td align="right">{formatQuantity(line.reservedByOtherOrders)}</Td>
                <Td align="right">{formatQuantity(line.available)}</Td>
                <Td align="right" className={Number(line.shortage) > 0 ? 'font-semibold text-rose-700' : ''}>
                  {Number(line.shortage) > 0 ? formatQuantity(line.shortage) : '—'}
                </Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {!availability.sufficient && (
        <Alert tone="error">Stock is short for this order. It cannot be approved in full.</Alert>
      )}
    </div>
  );
}

/** Approval. A short order is approved only with partial fulfilment authorised and a reason. */
function ApprovalPanel({ order, sufficient, onDone, onError }) {
  const [authorised, setAuthorised] = useState(false);
  const [reason, setReason] = useState('');
  const [rejectReason, setRejectReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');

  const approve = async () => {
    setMessage('');
    if (!sufficient && authorised && !reason.trim()) return setMessage('Enter the reason for approving in part.');
    setBusy(true);
    try {
      await apiClient.post(`/sales-orders/${order.id}/approve`, {
        partialFulfilmentAuthorised: authorised,
        partialFulfilmentReason: reason.trim() || null,
      });
      onDone(`${order.orderNo} approved.`);
    } catch (error) {
      const text = toApiError(error).message;
      setMessage(text);
      onError(text);
    } finally {
      setBusy(false);
    }
  };

  const reject = async () => {
    setBusy(true);
    try {
      await apiClient.post(`/sales-orders/${order.id}/reject`, { reason: rejectReason.trim() || null });
      onDone(`${order.orderNo} rejected.`);
    } catch (error) {
      onError(toApiError(error).message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4 rounded-lg border border-stone-200 p-4">
      <h3 className="text-sm font-semibold text-stone-800">Decision</h3>
      {message && <Alert tone="error">{message}</Alert>}
      {!sufficient && (
        <div className="space-y-3 rounded-lg bg-amber-50 p-3">
          <p className="text-sm text-amber-900">
            Approving in full is not possible. You can approve in part: short lines are reduced to the available stock and the
            original quantity is kept in the history. The reason is recorded with your name.
          </p>
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={authorised} onChange={(e) => setAuthorised(e.target.checked)} className="h-4 w-4 rounded border-stone-300" />
            Authorise partial fulfilment
          </label>
          {authorised && (
            <Field label="Reason (required)">
              <input className={inputClass} maxLength={255} value={reason} onChange={(e) => setReason(e.target.value)} />
            </Field>
          )}
        </div>
      )}
      <div className="flex flex-wrap items-end gap-3">
        <button type="button" onClick={approve} disabled={busy || (!sufficient && !authorised)} className={buttonPrimary}>
          {busy ? 'Working…' : sufficient ? 'Approve order' : 'Approve in part'}
        </button>
        <Field label="Rejection reason (optional)" className="min-w-[14rem] flex-1">
          <input className={inputClass} maxLength={255} value={rejectReason} onChange={(e) => setRejectReason(e.target.value)} />
        </Field>
        <button type="button" onClick={reject} disabled={busy} className={buttonSecondary}>Reject order</button>
      </div>
    </div>
  );
}

/** Moves an approved order to invoicing. The invoice amounts and GST split are calculated by the server. */
function InvoicePanel({ order, onDone, onError }) {
  const [busy, setBusy] = useState(false);
  const invoice = async () => {
    setBusy(true);
    try {
      const { data } = await apiClient.post('/invoices', { salesOrderId: order.id });
      onDone(`Invoice ${data.invoiceNo} issued for ${order.orderNo}.`);
    } catch (error) {
      onError(toApiError(error).message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="flex items-center justify-between gap-3 rounded-lg border border-stone-200 p-4">
      <p className="text-sm text-stone-700">This order is approved and ready for invoicing.</p>
      <button type="button" onClick={invoice} disabled={busy} className={buttonPrimary}>Move to invoicing</button>
    </div>
  );
}

function toEditable(order) {
  return order.items.map((line) => ({
    productId: line.productId,
    label: `${line.sku} – ${line.productName}`,
    quantity: String(line.quantity),
    unitPrice: String(line.unitPrice),
  }));
}

function update(lines, index, patch) {
  return lines.map((line, i) => (i === index ? { ...line, ...patch } : line));
}
