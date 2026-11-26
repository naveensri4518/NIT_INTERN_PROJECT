import { useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import { formatDate, formatMoney, todayIso } from '../../utils/format';
import { ROLES } from '../../config/roles';
import {
  EmptyRow, Field, Td, Th, buttonPrimary, buttonSecondary, inputClass, loadStockItems,
  parseItemValue, rowsOf, useBanner, useLoader,
} from './common';

const GST_RATES = ['0', '0.1', '0.25', '1.5', '3', '5', '12', '18', '28'];

const emptyLine = () => ({ item: '', quantity: '', unitId: '', unitPrice: '', gstRate: '5' });

/** Purchases of raw and packaging materials. Receiving a purchase adds its quantities to stock. */
export default function PurchasesPage() {
  const { hasAnyRole } = useAuth();
  const canWrite = hasAnyRole([ROLES.ADMIN, ROLES.PRODUCTION]);
  const [showForm, setShowForm] = useState(false);
  const banner = useBanner();

  const purchases = useLoader(async () => (await apiClient.get('/purchases', { params: { size: 100 } })).data, []);
  const reference = useLoader(async () => {
    const [suppliers, units, items] = await Promise.all([
      apiClient.get('/suppliers', { params: { size: 200, active: true } }),
      apiClient.get('/reference/units'),
      loadStockItems(),
    ]);
    return {
      suppliers: rowsOf(suppliers.data),
      units: rowsOf(units.data),
      items: items.filter((item) => item.itemType !== 'FINISHED_PRODUCT'),
    };
  }, []);

  const receive = async (row) => {
    if (!window.confirm(`Receive ${row.purchaseNo}? Its quantities will be added to stock.`)) return;
    try {
      await apiClient.post(`/purchases/${row.id}/receive`);
      banner.succeed(`${row.purchaseNo} received. Stock updated.`);
      purchases.reload();
    } catch (error) {
      banner.fail(error);
    }
  };

  const cancel = async (row) => {
    if (!window.confirm(`Cancel draft ${row.purchaseNo}?`)) return;
    try {
      await apiClient.post(`/purchases/${row.id}/cancel`);
      banner.succeed(`${row.purchaseNo} cancelled.`);
      purchases.reload();
    } catch (error) {
      banner.fail(error);
    }
  };

  const rows = rowsOf(purchases.data);

  return (
    <section className="space-y-6">
      <PageHeader
        title="Purchases"
        description="Supplier purchases of raw and packaging materials. A receipt posts each line to stock at its purchase rate."
      />

      {banner.view}
      {purchases.error && <Alert tone="error">{purchases.error}</Alert>}
      {reference.error && <Alert tone="error">{reference.error}</Alert>}

      {canWrite && !showForm && (
        <button type="button" className={buttonPrimary} onClick={() => setShowForm(true)} disabled={reference.loading}>
          New purchase
        </button>
      )}

      {canWrite && showForm && reference.data && (
        <PurchaseForm
          reference={reference.data}
          onCancel={() => setShowForm(false)}
          onSaved={(purchaseNo) => {
            setShowForm(false);
            banner.succeed(`${purchaseNo} saved as a draft. Receive it to add stock.`);
            purchases.reload();
          }}
        />
      )}

      {purchases.loading && <Spinner label="Loading purchases" />}

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Purchase</Th>
              <Th>Supplier</Th>
              <Th>Invoice</Th>
              <Th>Date</Th>
              <Th align="right">Total</Th>
              <Th>Status</Th>
              {canWrite && <Th align="right">Actions</Th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {rows.length === 0 && !purchases.loading && <EmptyRow colSpan={canWrite ? 7 : 6} text="No purchases yet." />}
            {rows.map((row) => (
              <tr key={row.id} className="hover:bg-stone-50/70">
                <Td>{row.purchaseNo}</Td>
                <Td>{row.supplierName}</Td>
                <Td>{row.supplierInvoiceNo}</Td>
                <Td>{formatDate(row.purchaseDate)}</Td>
                <Td align="right">{formatMoney(row.grandTotal)}</Td>
                <Td><StatusBadge status={row.status} /></Td>
                {canWrite && (
                  <Td align="right">
                    {row.status === 'DRAFT' && (
                      <div className="flex justify-end gap-2">
                        <button type="button" className={buttonSecondary} onClick={() => receive(row)}>Receive</button>
                        <button type="button" className={buttonSecondary} onClick={() => cancel(row)}>Cancel</button>
                      </div>
                    )}
                  </Td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function PurchaseForm({ reference, onCancel, onSaved }) {
  const [header, setHeader] = useState({ supplierId: '', supplierInvoiceNo: '', purchaseDate: todayIso(), notes: '' });
  const [lines, setLines] = useState([emptyLine()]);
  const [errors, setErrors] = useState({});
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');

  const setLine = (index, key, value) => setLines((current) => current.map((line, i) => (i === index ? { ...line, [key]: value } : line)));

  const submit = async (event) => {
    event.preventDefault();
    const problems = {};
    if (!header.supplierId) problems.supplierId = 'Choose a supplier.';
    if (!header.supplierInvoiceNo.trim()) problems.supplierInvoiceNo = 'Enter the supplier invoice number.';
    if (!header.purchaseDate) problems.purchaseDate = 'Choose a date.';
    lines.forEach((line, i) => {
      if (!line.item) problems[`item${i}`] = 'Choose a material.';
      if (!(Number(line.quantity) > 0)) problems[`quantity${i}`] = 'Enter a quantity above zero.';
      if (!line.unitId) problems[`unit${i}`] = 'Choose the unit on the bill.';
      if (line.unitPrice === '' || Number(line.unitPrice) < 0) problems[`price${i}`] = 'Enter the rate per unit.';
    });
    setErrors(problems);
    setMessage('');
    if (Object.keys(problems).length) return;

    setSaving(true);
    try {
      const { data } = await apiClient.post('/purchases', {
        supplierId: Number(header.supplierId),
        supplierInvoiceNo: header.supplierInvoiceNo.trim(),
        purchaseDate: header.purchaseDate,
        notes: header.notes.trim() || null,
        items: lines.map((line) => {
          const { itemType, itemId } = parseItemValue(line.item);
          return {
            itemType,
            itemId,
            quantity: Number(line.quantity),
            unitId: Number(line.unitId),
            unitPrice: Number(line.unitPrice),
            gstRate: Number(line.gstRate),
          };
        }),
      });
      onSaved(data.purchaseNo);
    } catch (error) {
      setMessage(toApiError(error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="space-y-5 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      <h2 className="text-base font-semibold text-stone-900">New purchase</h2>
      {message && <Alert tone="error">{message}</Alert>}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Field label="Supplier">
          <select className={inputClass} value={header.supplierId} onChange={(e) => setHeader({ ...header, supplierId: e.target.value })}>
            <option value="">Select…</option>
            {reference.suppliers.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </select>
          {errors.supplierId && <span className="text-xs text-rose-700">{errors.supplierId}</span>}
        </Field>
        <Field label="Supplier invoice no.">
          <input className={inputClass} value={header.supplierInvoiceNo} onChange={(e) => setHeader({ ...header, supplierInvoiceNo: e.target.value })} />
          {errors.supplierInvoiceNo && <span className="text-xs text-rose-700">{errors.supplierInvoiceNo}</span>}
        </Field>
        <Field label="Purchase date">
          <input type="date" className={inputClass} value={header.purchaseDate} onChange={(e) => setHeader({ ...header, purchaseDate: e.target.value })} />
        </Field>
        <Field label="Notes">
          <input className={inputClass} value={header.notes} maxLength={500} onChange={(e) => setHeader({ ...header, notes: e.target.value })} />
        </Field>
      </div>

      <div className="space-y-3">
        {lines.map((line, index) => (
          <div key={index} className="grid gap-3 rounded-lg border border-stone-200 p-3 md:grid-cols-[2fr_1fr_1fr_1fr_1fr_auto] md:items-end">
            <Field label="Material">
              <select className={inputClass} value={line.item} onChange={(e) => setLine(index, 'item', e.target.value)}>
                <option value="">Select…</option>
                {reference.items.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}
              </select>
              {errors[`item${index}`] && <span className="text-xs text-rose-700">{errors[`item${index}`]}</span>}
            </Field>
            <Field label="Quantity">
              <input type="number" min="0" step="0.001" className={inputClass} value={line.quantity} onChange={(e) => setLine(index, 'quantity', e.target.value)} />
              {errors[`quantity${index}`] && <span className="text-xs text-rose-700">{errors[`quantity${index}`]}</span>}
            </Field>
            <Field label="Unit on bill">
              <select className={inputClass} value={line.unitId} onChange={(e) => setLine(index, 'unitId', e.target.value)}>
                <option value="">Select…</option>
                {reference.units.map((u) => <option key={u.id} value={u.id}>{u.code} – {u.name}</option>)}
              </select>
              {errors[`unit${index}`] && <span className="text-xs text-rose-700">{errors[`unit${index}`]}</span>}
            </Field>
            <Field label="Rate per unit (₹)">
              <input type="number" min="0" step="0.0001" className={inputClass} value={line.unitPrice} onChange={(e) => setLine(index, 'unitPrice', e.target.value)} />
              {errors[`price${index}`] && <span className="text-xs text-rose-700">{errors[`price${index}`]}</span>}
            </Field>
            <Field label="GST %">
              <select className={inputClass} value={line.gstRate} onChange={(e) => setLine(index, 'gstRate', e.target.value)}>
                {GST_RATES.map((rate) => <option key={rate} value={rate}>{rate}%</option>)}
              </select>
            </Field>
            <button type="button" className={buttonSecondary} disabled={lines.length === 1} onClick={() => setLines(lines.filter((_, i) => i !== index))}>Remove</button>
          </div>
        ))}
        <button type="button" className="text-sm font-medium text-orange-700 hover:underline" onClick={() => setLines([...lines, emptyLine()])}>+ Add line</button>
      </div>

      <p className="text-xs text-stone-500">
        Quantities are converted to the material's stock unit when the purchase is received. A unit with no rule for the
        material is rejected here. Add the rule under Stock operations first.
      </p>

      <div className="flex justify-end gap-2">
        <button type="button" className={buttonSecondary} onClick={onCancel} disabled={saving}>Cancel</button>
        <button type="submit" className={buttonPrimary} disabled={saving}>{saving ? 'Saving…' : 'Save draft'}</button>
      </div>
    </form>
  );
}
