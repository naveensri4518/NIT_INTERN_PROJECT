import { useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import { ROLES } from '../../config/roles';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import Modal from '../../components/ui/Modal';
import { formatDate, formatDateTime, formatMoney, todayIso } from '../../utils/format';
import {
  EmptyRow, Field, Td, Th, buttonPrimary, buttonSecondary, cardClass, inputClass, rowsOf, useBanner, useLoader,
} from '../inventory/common';

const MODES = ['CASH', 'UPI', 'NEFT', 'RTGS', 'CHEQUE', 'CARD'];

/** Customer payments. A payment is split across invoices. Money not applied to an invoice stays as the customer's advance. */
export default function PaymentsPage() {
  const { hasAnyRole } = useAuth();
  const isAdmin = hasAnyRole([ROLES.ADMIN]);
  const [showForm, setShowForm] = useState(false);
  const [selectedId, setSelectedId] = useState(null);
  const banner = useBanner();

  const list = useLoader(async () => (await apiClient.get('/payments', { params: { size: 100 } })).data, []);
  const rows = rowsOf(list.data);

  return (
    <section className="space-y-6">
      <PageHeader
        title="Payments"
        description="Money received from customers. A payment is applied to invoices and can never exceed what is owed, unless the extra is kept as advance. Voided payments stay on record."
        actions={isAdmin && !showForm ? (
          <button type="button" className={buttonPrimary} onClick={() => setShowForm(true)}>Record payment</button>
        ) : null}
      />

      {banner.view}
      {list.error && <Alert tone="error">{list.error}</Alert>}

      {isAdmin && showForm && (
        <PaymentForm
          onCancel={() => setShowForm(false)}
          onSaved={(paymentNo) => {
            setShowForm(false);
            banner.succeed(`Payment ${paymentNo} recorded.`);
            list.reload();
          }}
        />
      )}

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Payment</Th>
              <Th>Customer</Th>
              <Th>Date</Th>
              <Th>Mode</Th>
              <Th>Reference</Th>
              <Th align="right">Amount</Th>
              <Th align="right">Advance left</Th>
              <Th>Status</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {rows.length === 0 && !list.loading && <EmptyRow colSpan={8} text="No payments recorded yet." />}
            {rows.map((row) => (
              <tr key={row.id} className={`hover:bg-stone-50/70 ${selectedId === row.id ? 'bg-orange-50/60' : ''}`}>
                <Td>
                  <button type="button" className="font-medium text-orange-800 hover:underline" onClick={() => setSelectedId(row.id)}>
                    {row.paymentNo}
                  </button>
                </Td>
                <Td>{row.customerName}</Td>
                <Td>{formatDate(row.paymentDate)}</Td>
                <Td>{row.mode}</Td>
                <Td>{row.referenceNo ?? '—'}</Td>
                <Td align="right">{formatMoney(row.amount)}</Td>
                <Td align="right">{formatMoney(row.unallocatedAmount)}</Td>
                <Td><StatusBadge status={row.status} /></Td>
              </tr>
            ))}
            {list.loading && <EmptyRow colSpan={8} text="Loading payments…" />}
          </tbody>
        </table>
      </div>

      {selectedId && (
        <PaymentDetail
          key={selectedId}
          paymentId={selectedId}
          isAdmin={isAdmin}
          onChanged={(text) => {
            banner.succeed(text);
            list.reload();
          }}
          onFail={banner.fail}
        />
      )}
    </section>
  );
}

function PaymentDetail({ paymentId, isAdmin, onChanged, onFail }) {
  const detail = useLoader(async () => (await apiClient.get(`/payments/${paymentId}`)).data, [paymentId]);
  const [dialog, setDialog] = useState(null);
  const payment = detail.data;

  if (detail.loading && !payment) return <Spinner label="Loading payment" />;
  if (detail.error) return <Alert tone="error">{detail.error}</Alert>;
  if (!payment) return null;

  const isActive = payment.status === 'ACTIVE';

  return (
    <article className={`${cardClass} space-y-4`}>
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <h2 className="text-lg font-semibold text-stone-900">
            Payment {payment.paymentNo} <StatusBadge status={payment.status} />
          </h2>
          <p className="mt-1 text-sm text-stone-600">
            {payment.customerName} · {formatDate(payment.paymentDate)} · {payment.mode}
            {payment.referenceNo ? ` · Ref ${payment.referenceNo}` : ''} · Received by {payment.receivedBy}
          </p>
          {payment.remarks && <p className="mt-1 text-sm text-stone-600">{payment.remarks}</p>}
          {!isActive && (
            <p className="mt-2 text-sm text-rose-700">
              Voided by {payment.voidedBy} on {formatDateTime(payment.voidedAt)}: {payment.voidReason}
            </p>
          )}
        </div>
        {isAdmin && isActive && (
          <div className="flex flex-wrap gap-2">
            {Number(payment.unallocatedAmount) > 0 && (
              <button type="button" className={buttonSecondary} onClick={() => setDialog('advance')}>Apply advance</button>
            )}
            <button type="button" className={buttonSecondary} onClick={() => setDialog('void')}>Void payment</button>
          </div>
        )}
      </div>

      <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm sm:max-w-md">
        <dt className="text-stone-600">Amount received</dt><dd className="text-right">{formatMoney(payment.amount)}</dd>
        <dt className="text-stone-600">Applied to invoices</dt>
        <dd className="text-right">{formatMoney(payment.allocations.reduce((sum, a) => sum + Number(a.amount), 0))}</dd>
        <dt className="text-stone-600">Advance left</dt><dd className="text-right">{formatMoney(payment.unallocatedAmount)}</dd>
      </dl>

      {payment.allocations.length > 0 && (
        <div className="overflow-x-auto rounded-lg border border-stone-200">
          <table className="min-w-full divide-y divide-stone-200 text-sm">
            <thead className="bg-stone-50">
              <tr>
                <Th>Invoice</Th>
                <Th align="right">Applied</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {payment.allocations.map((a) => (
                <tr key={a.invoiceId}>
                  <Td>{a.invoiceNo}</Td>
                  <Td align="right">{formatMoney(a.amount)}</Td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {dialog === 'void' && (
        <VoidDialog
          payment={payment}
          onClose={() => setDialog(null)}
          onVoided={() => {
            setDialog(null);
            onChanged(`Payment ${payment.paymentNo} voided. Its invoices are open again.`);
            detail.reload();
          }}
          onFail={(error) => {
            setDialog(null);
            onFail(error);
          }}
        />
      )}

      {dialog === 'advance' && (
        <ApplyAdvanceDialog
          payment={payment}
          onClose={() => setDialog(null)}
          onApplied={(invoiceNo) => {
            setDialog(null);
            onChanged(`Advance applied to ${invoiceNo}.`);
            detail.reload();
          }}
          onFail={(error) => {
            setDialog(null);
            onFail(error);
          }}
        />
      )}
    </article>
  );
}

/** Loads the customer's invoices that still have money to pay, for the allocation and advance screens. */
function useOpenInvoices(customerId) {
  const [state, setState] = useState({ loading: false, rows: [], error: '' });
  useEffect(() => {
    if (!customerId) {
      setState({ loading: false, rows: [], error: '' });
      return undefined;
    }
    let active = true;
    setState({ loading: true, rows: [], error: '' });
    apiClient.get('/invoices', { params: { customerId, size: 100 } })
      .then(({ data }) => {
        if (!active) return;
        const open = rowsOf(data).filter((inv) => inv.status !== 'CANCELLED' && Number(inv.outstanding) > 0);
        setState({ loading: false, rows: open, error: '' });
      })
      .catch((error) => active && setState({ loading: false, rows: [], error: toApiError(error).message }));
    return () => {
      active = false;
    };
  }, [customerId]);
  return state;
}

function VoidDialog({ payment, onClose, onVoided, onFail }) {
  const [reason, setReason] = useState('');
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);

  const submit = async (event) => {
    event.preventDefault();
    if (!reason.trim()) {
      setMessage('Enter a reason. The payment record is kept.');
      return;
    }
    setSaving(true);
    try {
      await apiClient.post(`/payments/${payment.id}/void`, { reason: reason.trim() });
      onVoided();
    } catch (error) {
      onFail(error);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open
      title={`Void payment ${payment.paymentNo}?`}
      description="The money no longer counts against any invoice. The row stays on record with the reason."
      onClose={onClose}
      dismissible={!saving}
      footer={(
        <>
          <button type="button" className={buttonSecondary} onClick={onClose} disabled={saving}>Keep it</button>
          <button type="submit" form="void-form" className={buttonPrimary} disabled={saving}>Void payment</button>
        </>
      )}
    >
      <form id="void-form" onSubmit={submit} noValidate className="space-y-3">
        {message && <Alert tone="error">{message}</Alert>}
        <Field label="Reason">
          <textarea className={inputClass} rows={3} maxLength={255} value={reason} onChange={(e) => setReason(e.target.value)} />
        </Field>
      </form>
    </Modal>
  );
}

function ApplyAdvanceDialog({ payment, onClose, onApplied, onFail }) {
  const invoices = useOpenInvoices(payment.customerId);
  const [invoiceId, setInvoiceId] = useState('');
  const [amount, setAmount] = useState('');
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);

  const submit = async (event) => {
    event.preventDefault();
    if (!invoiceId) {
      setMessage('Choose an invoice.');
      return;
    }
    if (!(Number(amount) > 0)) {
      setMessage('Enter an amount greater than zero.');
      return;
    }
    setSaving(true);
    try {
      await apiClient.post(`/payments/${payment.id}/allocations`, { invoiceId: Number(invoiceId), amount: Number(amount) });
      const invoiceNo = invoices.rows.find((inv) => String(inv.id) === invoiceId)?.invoiceNo ?? 'the invoice';
      onApplied(invoiceNo);
    } catch (error) {
      onFail(error);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open
      title="Apply advance to an invoice"
      description={`${formatMoney(payment.unallocatedAmount)} is left unapplied on this payment. The server refuses any amount above an invoice's outstanding balance.`}
      onClose={onClose}
      dismissible={!saving}
      footer={(
        <>
          <button type="button" className={buttonSecondary} onClick={onClose} disabled={saving}>Close</button>
          <button type="submit" form="advance-form" className={buttonPrimary} disabled={saving || invoices.loading}>Apply</button>
        </>
      )}
    >
      <form id="advance-form" onSubmit={submit} noValidate className="space-y-4">
        {message && <Alert tone="error">{message}</Alert>}
        {invoices.error && <Alert tone="error">{invoices.error}</Alert>}
        {invoices.loading && <Spinner label="Loading open invoices" />}
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Invoice">
            <select className={inputClass} value={invoiceId} onChange={(e) => setInvoiceId(e.target.value)}>
              <option value="">Select an invoice…</option>
              {invoices.rows.map((inv) => (
                <option key={inv.id} value={inv.id}>{inv.invoiceNo} – outstanding {formatMoney(inv.outstanding)}</option>
              ))}
            </select>
          </Field>
          <Field label="Amount">
            <input type="number" min="0" step="0.01" className={inputClass} value={amount} onChange={(e) => setAmount(e.target.value)} />
          </Field>
        </div>
      </form>
    </Modal>
  );
}

function PaymentForm({ onCancel, onSaved }) {
  const [customers, setCustomers] = useState({ loading: true, rows: [], error: '' });
  const [customerId, setCustomerId] = useState('');
  const [header, setHeader] = useState({
    amount: '', paymentDate: todayIso(), mode: 'CASH', referenceNo: '', remarks: '', keepRemainderAsAdvance: false,
  });
  const [allocations, setAllocations] = useState({});
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);
  const invoices = useOpenInvoices(customerId);

  useEffect(() => {
    let active = true;
    apiClient.get('/customers', { params: { active: true, size: 200 } })
      .then(({ data }) => active && setCustomers({ loading: false, rows: rowsOf(data), error: '' }))
      .catch((error) => active && setCustomers({ loading: false, rows: [], error: toApiError(error).message }));
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    setAllocations({});
  }, [customerId]);

  const allocatedTotal = Object.values(allocations).reduce((sum, value) => sum + (Number(value) || 0), 0);
  const received = Number(header.amount) || 0;
  const remainder = received - allocatedTotal;

  const submit = async (event) => {
    event.preventDefault();
    if (!customerId) {
      setMessage('Choose a customer.');
      return;
    }
    if (!(received > 0)) {
      setMessage('Enter the amount received.');
      return;
    }
    if (header.mode !== 'CASH' && !header.referenceNo.trim()) {
      setMessage(`${header.mode} payments need a reference number.`);
      return;
    }
    const items = invoices.rows
      .filter((inv) => Number(allocations[inv.id]) > 0)
      .map((inv) => ({ invoiceId: inv.id, amount: Number(allocations[inv.id]) }));
    if (allocatedTotal > received) {
      setMessage('The amounts applied to invoices are more than the amount received.');
      return;
    }
    if (remainder > 0 && !header.keepRemainderAsAdvance) {
      setMessage(`${formatMoney(remainder)} is not applied to any invoice. Apply it, or tick "keep as advance".`);
      return;
    }

    setSaving(true);
    setMessage('');
    try {
      const { data } = await apiClient.post('/payments', {
        customerId: Number(customerId),
        amount: received,
        paymentDate: header.paymentDate,
        mode: header.mode,
        referenceNo: header.referenceNo.trim() || null,
        remarks: header.remarks.trim() || null,
        keepRemainderAsAdvance: header.keepRemainderAsAdvance,
        allocations: items,
      });
      onSaved(data.paymentNo);
    } catch (error) {
      setMessage(toApiError(error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="space-y-5 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      <h2 className="text-base font-semibold text-stone-900">Record payment</h2>
      {message && <Alert tone="error">{message}</Alert>}
      {customers.error && <Alert tone="error">{customers.error}</Alert>}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Field label="Customer">
          <select className={inputClass} value={customerId} disabled={customers.loading} onChange={(e) => setCustomerId(e.target.value)}>
            <option value="">{customers.loading ? 'Loading…' : 'Select a customer…'}</option>
            {customers.rows.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
        </Field>
        <Field label="Amount received">
          <input type="number" min="0" step="0.01" className={inputClass} value={header.amount} onChange={(e) => setHeader({ ...header, amount: e.target.value })} />
        </Field>
        <Field label="Payment date">
          <input type="date" className={inputClass} value={header.paymentDate} onChange={(e) => setHeader({ ...header, paymentDate: e.target.value })} />
        </Field>
        <Field label="Mode">
          <select className={inputClass} value={header.mode} onChange={(e) => setHeader({ ...header, mode: e.target.value })}>
            {MODES.map((mode) => <option key={mode} value={mode}>{mode}</option>)}
          </select>
        </Field>
        <Field label="Reference no." hint={header.mode === 'CASH' ? 'Optional for cash' : 'Required for this mode'}>
          <input className={inputClass} maxLength={60} value={header.referenceNo} onChange={(e) => setHeader({ ...header, referenceNo: e.target.value })} />
        </Field>
        <Field label="Remarks">
          <input className={inputClass} maxLength={255} value={header.remarks} onChange={(e) => setHeader({ ...header, remarks: e.target.value })} />
        </Field>
      </div>

      {customerId && (
        <div className="space-y-3">
          <h3 className="text-sm font-semibold text-stone-900">Apply to invoices</h3>
          {invoices.loading && <Spinner label="Loading open invoices" />}
          {invoices.error && <Alert tone="error">{invoices.error}</Alert>}
          {!invoices.loading && invoices.rows.length === 0 && (
            <p className="text-sm text-stone-500">This customer has no open invoices. Record the money as advance.</p>
          )}
          {invoices.rows.length > 0 && (
            <div className="overflow-x-auto rounded-lg border border-stone-200">
              <table className="min-w-full divide-y divide-stone-200 text-sm">
                <thead className="bg-stone-50">
                  <tr>
                    <Th>Invoice</Th>
                    <Th>Date</Th>
                    <Th align="right">Outstanding</Th>
                    <Th align="right">Apply</Th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {invoices.rows.map((inv) => (
                    <tr key={inv.id}>
                      <Td>{inv.invoiceNo}</Td>
                      <Td>{formatDate(inv.invoiceDate)}</Td>
                      <Td align="right">{formatMoney(inv.outstanding)}</Td>
                      <Td align="right">
                        <input
                          type="number"
                          min="0"
                          step="0.01"
                          max={inv.outstanding}
                          value={allocations[inv.id] ?? ''}
                          onChange={(e) => setAllocations({ ...allocations, [inv.id]: e.target.value })}
                          className={`${inputClass} w-36 text-right`}
                        />
                      </Td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <p className="text-sm text-stone-600">
            Applied {formatMoney(allocatedTotal)} of {formatMoney(received)} received.
            {remainder > 0 && ` ${formatMoney(remainder)} is left over.`}
          </p>
          {remainder > 0 && (
            <label className="flex items-center gap-2 text-sm text-stone-700">
              <input
                type="checkbox"
                checked={header.keepRemainderAsAdvance}
                onChange={(e) => setHeader({ ...header, keepRemainderAsAdvance: e.target.checked })}
              />
              Keep the rest as the customer&apos;s advance
            </label>
          )}
        </div>
      )}

      <div className="flex justify-end gap-2">
        <button type="button" className={buttonSecondary} onClick={onCancel} disabled={saving}>Cancel</button>
        <button type="submit" className={buttonPrimary} disabled={saving}>{saving ? 'Saving…' : 'Record payment'}</button>
      </div>
    </form>
  );
}
