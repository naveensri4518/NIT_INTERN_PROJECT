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
import { formatDate, formatDateTime, formatMoney, formatQuantity, todayIso } from '../../utils/format';
import {
  EmptyRow, Field, Td, Th, buttonPrimary, buttonSecondary, cardClass, inputClass, rowsOf, useBanner, useLoader,
} from '../inventory/common';

const STATUS_OPTIONS = [
  ['', 'All statuses'],
  ['ISSUED', 'Issued'],
  ['PARTIALLY_PAID', 'Partly paid'],
  ['PAID', 'Paid'],
  ['CANCELLED', 'Cancelled'],
];

const PAYMENT_STATUS_LABELS = { ACTIVE: 'Active', VOIDED: 'Voided' };

/** GST invoices. Lists live invoices and shows one in full, with its payments, credit notes and history. */
export default function InvoicesPage() {
  const { hasAnyRole } = useAuth();
  const isAdmin = hasAnyRole([ROLES.ADMIN]);
  const [status, setStatus] = useState('');
  const [selectedId, setSelectedId] = useState(null);
  const banner = useBanner();

  const list = useLoader(
    async () => (await apiClient.get('/invoices', { params: { size: 100, status: status || undefined } })).data,
    [status],
  );
  const rows = rowsOf(list.data);

  return (
    <section className="space-y-6">
      <PageHeader
        title="Invoices"
        description="GST tax invoices. Numbers follow the financial year and never repeat. Posted invoices are not deleted. A wrong invoice is cancelled, or corrected with a credit note."
      />

      {banner.view}
      {list.error && <Alert tone="error">{list.error}</Alert>}

      <div className="flex flex-wrap items-end gap-3">
        <Field label="Status" className="w-56">
          <select className={inputClass} value={status} onChange={(e) => setStatus(e.target.value)}>
            {STATUS_OPTIONS.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </Field>
      </div>

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Invoice</Th>
              <Th>Customer</Th>
              <Th>Invoice date</Th>
              <Th>Due date</Th>
              <Th align="right">Total</Th>
              <Th align="right">Outstanding</Th>
              <Th>Status</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {rows.length === 0 && !list.loading && <EmptyRow colSpan={7} text="No invoices yet. Issue one from an approved order." />}
            {rows.map((row) => (
              <tr key={row.id} className={`hover:bg-stone-50/70 ${selectedId === row.id ? 'bg-orange-50/60' : ''}`}>
                <Td>
                  <button type="button" className="font-medium text-orange-800 hover:underline" onClick={() => setSelectedId(row.id)}>
                    {row.invoiceNo}
                  </button>
                </Td>
                <Td>{row.customerName}</Td>
                <Td>{formatDate(row.invoiceDate)}</Td>
                <Td>{formatDate(row.dueDate)}</Td>
                <Td align="right">{formatMoney(row.grandTotal)}</Td>
                <Td align="right">{formatMoney(row.outstanding)}</Td>
                <Td><StatusBadge status={row.status} /></Td>
              </tr>
            ))}
            {list.loading && <EmptyRow colSpan={7} text="Loading invoices…" />}
          </tbody>
        </table>
      </div>

      {selectedId && (
        <InvoiceDetail
          key={selectedId}
          invoiceId={selectedId}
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

function InvoiceDetail({ invoiceId, isAdmin, onChanged, onFail }) {
  const detail = useLoader(async () => (await apiClient.get(`/invoices/${invoiceId}`)).data, [invoiceId]);
  const [dialog, setDialog] = useState(null);
  const [busy, setBusy] = useState(false);
  const invoice = detail.data;

  if (detail.loading && !invoice) return <Spinner label="Loading invoice" />;
  if (detail.error) return <Alert tone="error">{detail.error}</Alert>;
  if (!invoice) return null;

  const cancellable = isAdmin && invoice.status === 'ISSUED';
  const creditable = isAdmin && invoice.status !== 'CANCELLED';

  const cancelInvoice = async (reason) => {
    setBusy(true);
    try {
      const { data } = await apiClient.post(`/invoices/${invoice.id}/cancel`, { reason });
      setDialog(null);
      onChanged(`Invoice ${data.invoiceNo} cancelled. Its number stays in the sequence.`);
      detail.reload();
    } catch (error) {
      setDialog(null);
      onFail(error);
    } finally {
      setBusy(false);
    }
  };

  return (
    <article className={`${cardClass} space-y-6`}>
      <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <h2 className="text-lg font-semibold text-stone-900">
            Invoice {invoice.invoiceNo} <StatusBadge status={invoice.status} />
          </h2>
          <p className="mt-1 text-sm text-stone-600">
            Financial year {invoice.financialYear} · Invoice date {formatDate(invoice.invoiceDate)} · Due {formatDate(invoice.dueDate)}
            {invoice.salesOrderId && ' · From a sales order'}
          </p>
          {invoice.status === 'CANCELLED' && (
            <p className="mt-2 text-sm text-rose-700">Cancelled: {invoice.cancelReason}</p>
          )}
        </div>
        <div className="flex flex-wrap gap-2">
          <button type="button" className={buttonSecondary} onClick={() => downloadPdf(invoice, onFail)}>Download PDF</button>
          {creditable && <button type="button" className={buttonSecondary} onClick={() => setDialog('credit')}>Issue credit note</button>}
          {cancellable && <button type="button" className={buttonSecondary} onClick={() => setDialog('cancel')}>Cancel invoice</button>}
        </div>
      </div>

      <div className="grid gap-4 md:grid-cols-2">
        <PartyBox title="Seller" party={invoice.seller} />
        <PartyBox
          title="Buyer"
          party={invoice.buyer}
          extra={`Place of supply: ${invoice.placeOfSupply} ${invoice.placeOfSupplyName ?? ''} (${invoice.supplyType === 'INTRA_STATE' ? 'intra-state' : 'inter-state'})`}
        />
      </div>

      <div className="overflow-x-auto rounded-lg border border-stone-200">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Product</Th>
              <Th>HSN</Th>
              <Th align="right">Qty</Th>
              <Th align="right">Rate</Th>
              <Th align="right">Taxable</Th>
              <Th align="right">GST</Th>
              <Th align="right">CGST</Th>
              <Th align="right">SGST</Th>
              <Th align="right">IGST</Th>
              <Th align="right">Line total</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {invoice.lines.map((line) => (
              <tr key={line.id}>
                <Td>{line.productSku} – {line.productName}</Td>
                <Td>{line.hsnCode}</Td>
                <Td align="right">{formatQuantity(line.quantity)} {line.unitCode}</Td>
                <Td align="right">{formatMoney(line.unitPrice)}</Td>
                <Td align="right">{formatMoney(line.taxableAmount)}</Td>
                <Td align="right">{line.gstRate}%</Td>
                <Td align="right">{formatMoney(line.cgstAmount)}</Td>
                <Td align="right">{formatMoney(line.sgstAmount)}</Td>
                <Td align="right">{formatMoney(line.igstAmount)}</Td>
                <Td align="right">{formatMoney(line.lineTotal)}</Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="grid gap-4 md:grid-cols-2">
        <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm">
          <dt className="text-stone-600">Taxable value</dt><dd className="text-right">{formatMoney(invoice.taxableTotal)}</dd>
          <dt className="text-stone-600">CGST</dt><dd className="text-right">{formatMoney(invoice.cgstTotal)}</dd>
          <dt className="text-stone-600">SGST</dt><dd className="text-right">{formatMoney(invoice.sgstTotal)}</dd>
          <dt className="text-stone-600">IGST</dt><dd className="text-right">{formatMoney(invoice.igstTotal)}</dd>
          <dt className="font-semibold text-stone-900">Invoice total</dt><dd className="text-right font-semibold">{formatMoney(invoice.grandTotal)}</dd>
          <dt className="text-stone-600">Paid</dt><dd className="text-right">{formatMoney(invoice.paid)}</dd>
          <dt className="text-stone-600">Credited</dt><dd className="text-right">{formatMoney(invoice.credited)}</dd>
          <dt className="font-semibold text-stone-900">Outstanding</dt><dd className="text-right font-semibold">{formatMoney(invoice.outstanding)}</dd>
        </dl>
        <p className="text-sm text-stone-700">
          <span className="font-medium">Amount in words:</span> {invoice.amountInWords}
        </p>
      </div>

      <div className="grid gap-6 lg:grid-cols-3">
        <Section title="Payments">
          {invoice.payments.length === 0 ? <Empty text="No payments against this invoice." /> : (
            <ul className="space-y-2 text-sm">
              {invoice.payments.map((p) => (
                <li key={`${p.paymentId}-${p.allocatedAmount}`} className="flex justify-between gap-2">
                  <span>{p.paymentNo} · {formatDate(p.paymentDate)} · {p.mode}{p.referenceNo ? ` · ${p.referenceNo}` : ''}
                    {p.status === 'VOIDED' && <em className="text-rose-700"> ({PAYMENT_STATUS_LABELS[p.status]})</em>}
                  </span>
                  <span>{formatMoney(p.allocatedAmount)}</span>
                </li>
              ))}
            </ul>
          )}
        </Section>

        <Section title="Credit notes">
          {invoice.creditNotes.length === 0 ? <Empty text="No credit notes." /> : (
            <ul className="space-y-2 text-sm">
              {invoice.creditNotes.map((c) => (
                <li key={c.id} className="flex justify-between gap-2">
                  <span>{c.creditNoteNo} · {formatDate(c.creditNoteDate)} · {c.reason}</span>
                  <span>{formatMoney(c.grandTotal)}</span>
                </li>
              ))}
            </ul>
          )}
        </Section>

        <Section title="History">
          {invoice.history.length === 0 ? <Empty text="No history." /> : (
            <ul className="space-y-2 text-sm">
              {invoice.history.map((h, index) => (
                <li key={`${h.occurredAt}-${index}`}>
                  <span className="text-stone-500">{formatDateTime(h.occurredAt)} · {h.actor ?? 'system'}</span>
                  <br />
                  {h.action}{h.details ? `: ${h.details}` : ''}
                </li>
              ))}
            </ul>
          )}
        </Section>
      </div>

      {dialog === 'cancel' && (
        <ReasonDialog
          title={`Cancel invoice ${invoice.invoiceNo}?`}
          description="Only an invoice with no payments, credit notes or dispatches can be cancelled. The number stays used, and the order goes back to approved."
          confirmLabel="Cancel invoice"
          busy={busy}
          onClose={() => setDialog(null)}
          onConfirm={cancelInvoice}
        />
      )}

      {dialog === 'credit' && (
        <CreditNoteDialog
          invoice={invoice}
          onClose={() => setDialog(null)}
          onSaved={(creditNoteNo) => {
            setDialog(null);
            onChanged(`Credit note ${creditNoteNo} issued against ${invoice.invoiceNo}.`);
            detail.reload();
          }}
        />
      )}
    </article>
  );
}

function PartyBox({ title, party, extra }) {
  return (
    <div className="rounded-lg border border-stone-200 p-4 text-sm">
      <h3 className="mb-2 font-semibold text-stone-900">{title}</h3>
      <p className="font-medium text-stone-900">{party.name}</p>
      <p className="whitespace-pre-line text-stone-700">{party.address}</p>
      <p className="text-stone-700">GSTIN: {party.gstin ?? '—'}</p>
      <p className="text-stone-700">State: {party.stateName ?? '—'} ({party.stateCode ?? '—'})</p>
      {extra && <p className="mt-1 text-stone-600">{extra}</p>}
    </div>
  );
}

function Section({ title, children }) {
  return (
    <div>
      <h3 className="mb-2 text-sm font-semibold text-stone-900">{title}</h3>
      {children}
    </div>
  );
}

function Empty({ text }) {
  return <p className="text-sm text-stone-500">{text}</p>;
}

/** Downloads the invoice PDF. The request carries the session cookie, so the browser never sees a token. */
async function downloadPdf(invoice, onFail) {
  try {
    const { data } = await apiClient.get(`/invoices/${invoice.id}/pdf`, { responseType: 'blob' });
    const url = URL.createObjectURL(new Blob([data], { type: 'application/pdf' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `${invoice.invoiceNo.replace(/\//g, '-')}.pdf`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (error) {
    onFail(error);
  }
}

function ReasonDialog({ title, description, confirmLabel, busy, onClose, onConfirm }) {
  const [reason, setReason] = useState('');
  const [message, setMessage] = useState('');

  const submit = (event) => {
    event.preventDefault();
    if (!reason.trim()) {
      setMessage('Enter a reason. It is kept on the invoice record.');
      return;
    }
    onConfirm(reason.trim());
  };

  return (
    <Modal
      open
      title={title}
      description={description}
      onClose={onClose}
      dismissible={!busy}
      footer={(
        <>
          <button type="button" className={buttonSecondary} onClick={onClose} disabled={busy}>Keep it</button>
          <button type="submit" form="reason-form" className={buttonPrimary} disabled={busy}>
            {busy ? 'Working…' : confirmLabel}
          </button>
        </>
      )}
    >
      <form id="reason-form" onSubmit={submit} noValidate className="space-y-3">
        {message && <Alert tone="error">{message}</Alert>}
        <Field label="Reason">
          <textarea className={inputClass} rows={3} maxLength={255} value={reason} onChange={(e) => setReason(e.target.value)} />
        </Field>
      </form>
    </Modal>
  );
}

function CreditNoteDialog({ invoice, onClose, onSaved }) {
  const [lines, setLines] = useState({ loading: true, rows: [], error: '' });
  const [quantities, setQuantities] = useState({});
  const [reason, setReason] = useState('');
  const [creditDate, setCreditDate] = useState(todayIso());
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let active = true;
    apiClient.get('/dispatches/remaining', { params: { invoiceId: invoice.id } })
      .then(({ data }) => active && setLines({ loading: false, rows: data, error: '' }))
      .catch((error) => active && setLines({ loading: false, rows: [], error: toApiError(error).message }));
    return () => {
      active = false;
    };
  }, [invoice.id]);

  // Quantity that can still be credited on a line: invoiced minus what earlier credit notes already cover.
  const creditableOf = (line) => Number(line.invoicedQuantity) - Number(line.creditedQuantity);

  const submit = async (event) => {
    event.preventDefault();
    if (!reason.trim()) {
      setMessage('Enter a reason for the credit note.');
      return;
    }
    const over = lines.rows.find((line) => Number(quantities[line.invoiceItemId] || 0) > creditableOf(line));
    if (over) {
      setMessage(`${over.productSku}: at most ${formatQuantity(creditableOf(over))} can be credited.`);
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
      const { data } = await apiClient.post(`/invoices/${invoice.id}/credit-notes`, {
        reason: reason.trim(),
        creditNoteDate: creditDate,
        lines: items,
      });
      onSaved(data.creditNoteNo);
    } catch (error) {
      setMessage(toApiError(error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open
      size="lg"
      title={`Credit note against ${invoice.invoiceNo}`}
      description="Credit note lines reverse tax at the rate on the invoice line. Goods returned to stock need a sales return as well."
      onClose={onClose}
      dismissible={!saving}
      footer={(
        <>
          <button type="button" className={buttonSecondary} onClick={onClose} disabled={saving}>Close</button>
          <button type="submit" form="credit-note-form" className={buttonPrimary} disabled={saving || lines.loading}>
            {saving ? 'Issuing…' : 'Issue credit note'}
          </button>
        </>
      )}
    >
      <form id="credit-note-form" onSubmit={submit} noValidate className="space-y-4">
        {message && <Alert tone="error">{message}</Alert>}
        {lines.error && <Alert tone="error">{lines.error}</Alert>}
        {lines.loading && <Spinner label="Loading invoice lines" />}

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Reason">
            <input className={inputClass} maxLength={255} value={reason} onChange={(e) => setReason(e.target.value)} />
          </Field>
          <Field label="Credit note date">
            <input type="date" className={inputClass} value={creditDate} onChange={(e) => setCreditDate(e.target.value)} />
          </Field>
        </div>

        {lines.rows.length > 0 && (
          <div className="overflow-x-auto rounded-lg border border-stone-200">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Product</Th>
                  <Th align="right">Invoiced</Th>
                  <Th align="right">Already credited</Th>
                  <Th align="right">Credit now</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {lines.rows.map((line) => (
                  <tr key={line.invoiceItemId}>
                    <Td>{line.productSku} – {line.productName}</Td>
                    <Td align="right">{formatQuantity(line.invoicedQuantity)} {line.unitCode}</Td>
                    <Td align="right">{formatQuantity(line.creditedQuantity)}</Td>
                    <Td align="right">
                      <input
                        type="number"
                        min="0"
                        step="0.001"
                        max={creditableOf(line)}
                        disabled={creditableOf(line) <= 0}
                        value={quantities[line.invoiceItemId] ?? ''}
                        onChange={(e) => setQuantities({ ...quantities, [line.invoiceItemId]: e.target.value })}
                        className={`${inputClass} w-28 text-right`}
                      />
                    </Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </form>
    </Modal>
  );
}
