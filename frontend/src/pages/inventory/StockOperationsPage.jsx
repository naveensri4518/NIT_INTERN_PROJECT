import { useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatQuantity } from '../../utils/format';
import {
  EmptyRow, Field, ITEM_TYPE_LABELS, Td, Th, buttonPrimary, buttonSecondary, inputClass, loadStockItems,
  parseItemValue, rowsOf, useBanner, useLoader,
} from './common';

const TABS = [
  { id: 'adjustment', label: 'Stock adjustment' },
  { id: 'return', label: 'Sales return' },
  { id: 'count', label: 'Physical count' },
  { id: 'units', label: 'Unit rules' },
];

/**
 * Manual stock work. Each action posts ledger movements through the backend. Balances are never edited directly.
 */
export default function StockOperationsPage() {
  const [tab, setTab] = useState('adjustment');
  const items = useLoader(() => loadStockItems(), []);

  return (
    <section className="space-y-6">
      <PageHeader
        title="Stock operations"
        description="Adjustments, sales returns, physical counts and unit rules. Each posting creates ledger rows that the balance is calculated from."
      />

      {items.error && <Alert tone="error">{items.error}</Alert>}

      <div role="tablist" className="flex flex-wrap gap-2 border-b border-stone-200">
        {TABS.map((item) => (
          <button
            key={item.id}
            type="button"
            role="tab"
            aria-selected={tab === item.id}
            onClick={() => setTab(item.id)}
            className={`-mb-px border-b-2 px-3 py-2 text-sm font-medium ${
              tab === item.id ? 'border-orange-600 text-orange-700' : 'border-transparent text-stone-600 hover:text-stone-900'
            }`}
          >
            {item.label}
          </button>
        ))}
      </div>

      {items.loading && <Spinner label="Loading items" />}
      {items.data && tab === 'adjustment' && <AdjustmentTab items={items.data} />}
      {items.data && tab === 'return' && <ReturnTab items={items.data} />}
      {items.data && tab === 'count' && <CountTab />}
      {items.data && tab === 'units' && <UnitRulesTab items={items.data} />}
    </section>
  );
}

function AdjustmentTab({ items }) {
  const banner = useBanner();
  const [form, setForm] = useState({ item: '', quantity: '', unitCost: '', reason: '' });
  const [saving, setSaving] = useState(false);

  const submit = async (event) => {
    event.preventDefault();
    if (!form.item) return banner.fail('Choose an item.');
    if (form.quantity === '' || Number(form.quantity) === 0) return banner.fail('Enter a quantity other than zero. Use a minus sign to remove stock.');
    if (!form.reason.trim()) return banner.fail('Enter a reason.');
    const { itemType, itemId } = parseItemValue(form.item);
    setSaving(true);
    try {
      await apiClient.post('/inventory/adjustments', {
        itemType,
        itemId,
        quantity: Number(form.quantity),
        unitCost: form.unitCost === '' ? null : Number(form.unitCost),
        reason: form.reason.trim(),
      });
      banner.succeed('Adjustment posted.');
      setForm({ item: form.item, quantity: '', unitCost: '', reason: '' });
    } catch (error) {
      banner.fail(error);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="max-w-2xl space-y-4 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      {banner.view}
      <p className="text-sm text-stone-600">Use this for stock found or lost outside production and dispatch. Positive adds stock, negative removes it.</p>
      <Field label="Item">
        <select className={inputClass} value={form.item} onChange={(e) => setForm({ ...form, item: e.target.value })}>
          <option value="">Select…</option>
          {items.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}
        </select>
      </Field>
      <Field label="Quantity (in the item's stock unit)">
        <input type="number" step="0.001" className={inputClass} value={form.quantity} onChange={(e) => setForm({ ...form, quantity: e.target.value })} />
      </Field>
      <Field label="Unit cost (optional, for added stock)" hint="Cost per stock unit. Set it for opening stock so the weighted average starts from a known value.">
        <input type="number" min="0" step="0.0001" className={inputClass} value={form.unitCost} onChange={(e) => setForm({ ...form, unitCost: e.target.value })} />
      </Field>
      <Field label="Reason">
        <input className={inputClass} maxLength={255} value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} />
      </Field>
      <button type="submit" className={buttonPrimary} disabled={saving}>{saving ? 'Posting…' : 'Post adjustment'}</button>
    </form>
  );
}

function ReturnTab({ items }) {
  const banner = useBanner();
  const products = items.filter((item) => item.itemType === 'FINISHED_PRODUCT');
  const dispatches = useLoader(async () => rowsOf((await apiClient.get('/dispatches', { params: { size: 100 } })).data), []);
  const [form, setForm] = useState({ product: '', quantity: '', dispatchId: '', reason: '' });
  const [saving, setSaving] = useState(false);

  const submit = async (event) => {
    event.preventDefault();
    if (!form.product) return banner.fail('Choose a product.');
    if (!(Number(form.quantity) > 0)) return banner.fail('Enter a quantity above zero.');
    if (!form.reason.trim()) return banner.fail('Enter a reason.');
    const product = products.find((p) => p.value === form.product);
    setSaving(true);
    try {
      await apiClient.post('/inventory/sales-returns', {
        productId: product.itemId,
        quantity: Number(form.quantity),
        dispatchId: form.dispatchId ? Number(form.dispatchId) : null,
        reason: form.reason.trim(),
      });
      banner.succeed('Return posted. Stock increased.');
      setForm({ product: '', quantity: '', dispatchId: '', reason: '' });
    } catch (error) {
      banner.fail(error);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="max-w-2xl space-y-4 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      {banner.view}
      <p className="text-sm text-stone-600">Goods a customer sends back go into stock as a sales return.</p>
      <Field label="Product">
        <select className={inputClass} value={form.product} onChange={(e) => setForm({ ...form, product: e.target.value })}>
          <option value="">Select…</option>
          {products.map((p) => <option key={p.value} value={p.value}>{p.label}</option>)}
        </select>
      </Field>
      <Field label="Quantity returned">
        <input type="number" min="0" step="0.001" className={inputClass} value={form.quantity} onChange={(e) => setForm({ ...form, quantity: e.target.value })} />
      </Field>
      <Field label="Original dispatch (optional)">
        <select className={inputClass} value={form.dispatchId} onChange={(e) => setForm({ ...form, dispatchId: e.target.value })} disabled={dispatches.loading}>
          <option value="">Not linked</option>
          {(dispatches.data ?? []).map((d) => <option key={d.id} value={d.id}>{d.dispatchNo} – {d.orderNo}</option>)}
        </select>
      </Field>
      <Field label="Reason">
        <input className={inputClass} maxLength={255} value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} />
      </Field>
      <button type="submit" className={buttonPrimary} disabled={saving}>{saving ? 'Posting…' : 'Post return'}</button>
    </form>
  );
}

function CountTab() {
  const banner = useBanner();
  const [itemType, setItemType] = useState('RAW_MATERIAL');
  const [remarks, setRemarks] = useState('');
  const [counts, setCounts] = useState({});
  const [saving, setSaving] = useState(false);
  const balances = useLoader(async () => {
    const { data } = await apiClient.get('/inventory/balances', { params: { itemType } });
    return data;
  }, [itemType]);

  useEffect(() => setCounts({}), [itemType]);

  const submit = async (event) => {
    event.preventDefault();
    const lines = (balances.data ?? [])
      .filter((row) => counts[row.itemId] !== undefined && counts[row.itemId] !== '')
      .map((row) => ({ itemId: row.itemId, countedQuantity: Number(counts[row.itemId]) }));
    if (lines.length === 0) return banner.fail('Enter a counted quantity for at least one item.');
    if (lines.some((line) => !(line.countedQuantity >= 0))) return banner.fail('Counted quantities cannot be negative.');
    setSaving(true);
    try {
      const { data } = await apiClient.post('/inventory/reconciliations', { itemType, remarks: remarks.trim() || null, lines });
      if (data.adjustedCount === 0) {
        banner.succeed(`Count matched the books for all ${lines.length} items. No adjustment posted.`);
      } else {
        banner.succeed(`${data.adjustedCount} of ${lines.length} items adjusted under ${data.documentNo}.`);
      }
      setCounts({});
      balances.reload();
    } catch (error) {
      banner.fail(error);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      {banner.view}
      <div className="grid gap-4 sm:grid-cols-3">
        <Field label="Count">
          <select className={inputClass} value={itemType} onChange={(e) => setItemType(e.target.value)}>
            {Object.entries(ITEM_TYPE_LABELS).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </Field>
        <Field label="Remarks">
          <input className={inputClass} maxLength={255} value={remarks} onChange={(e) => setRemarks(e.target.value)} />
        </Field>
      </div>
      {balances.error && <Alert tone="error">{balances.error}</Alert>}
      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Item</Th>
              <Th align="right">Book balance</Th>
              <Th align="right">Counted</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {(balances.data ?? []).length === 0 && !balances.loading && <EmptyRow colSpan={3} text="No items." />}
            {(balances.data ?? []).map((row) => (
              <tr key={row.itemId}>
                <Td>{row.code} – {row.name}</Td>
                <Td align="right">{formatQuantity(row.balanceQuantity)} {row.unitCode}</Td>
                <Td align="right">
                  <input
                    type="number"
                    min="0"
                    step="0.001"
                    value={counts[row.itemId] ?? ''}
                    onChange={(e) => setCounts({ ...counts, [row.itemId]: e.target.value })}
                    placeholder="Leave blank to skip"
                    className={`${inputClass} w-44 text-right`}
                  />
                </Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <button type="submit" className={buttonPrimary} disabled={saving || balances.loading}>
        {saving ? 'Posting…' : 'Post count'}
      </button>
    </form>
  );
}

function UnitRulesTab({ items }) {
  const banner = useBanner();
  const [item, setItem] = useState('');
  const { itemType, itemId } = item ? parseItemValue(item) : { itemType: null, itemId: null };
  const selected = items.find((entry) => entry.value === item);
  const units = useLoader(async () => rowsOf((await apiClient.get('/reference/units')).data), []);
  const rules = useLoader(async () => {
    if (!item) return [];
    const { data } = await apiClient.get('/inventory/unit-conversions', { params: { itemType, itemId } });
    return data;
  }, [item]);
  const [form, setForm] = useState({ from: '', to: '', factor: '' });

  const add = async (event) => {
    event.preventDefault();
    if (!item) return banner.fail('Choose an item first.');
    if (!form.from || !form.to) return banner.fail('Choose both units.');
    if (!(Number(form.factor) > 0)) return banner.fail('Enter a factor above zero.');
    try {
      await apiClient.post('/inventory/unit-conversions', {
        itemType,
        itemId,
        fromUnitId: Number(form.from),
        toUnitId: Number(form.to),
        factor: Number(form.factor),
      });
      banner.succeed('Rule added.');
      setForm({ from: '', to: '', factor: '' });
      rules.reload();
    } catch (error) {
      banner.fail(error);
    }
  };

  const remove = async (rule) => {
    if (!window.confirm(`Remove the rule 1 ${rule.fromUnitCode} = ${rule.factor} ${rule.toUnitCode}?`)) return;
    try {
      await apiClient.delete(`/inventory/unit-conversions/${rule.id}`);
      banner.succeed('Rule removed.');
      rules.reload();
    } catch (error) {
      banner.fail(error);
    }
  };

  return (
    <div className="space-y-5">
      {banner.view}
      <p className="max-w-3xl text-sm text-stone-600">
        Kilograms, grams, litres and millilitres convert automatically. Packets and cartons need a rule for each item,
        with one side equal to the item's stock unit. Example: for a material stocked in pieces, 1 carton = 24 pieces.
      </p>
      <Field label="Item">
        <select className={`${inputClass} max-w-xl`} value={item} onChange={(e) => setItem(e.target.value)}>
          <option value="">Select…</option>
          {items.map((entry) => <option key={entry.value} value={entry.value}>{entry.label}</option>)}
        </select>
      </Field>

      {selected && (
        <>
          <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Rule</Th>
                  <Th align="right"></Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {rules.error && <tr><td colSpan={2} className="px-4 py-3 text-rose-700">{rules.error}</td></tr>}
                {(rules.data ?? []).length === 0 && !rules.loading && <EmptyRow colSpan={2} text="No item rules yet." />}
                {(rules.data ?? []).map((rule) => (
                  <tr key={rule.id}>
                    <Td>1 {rule.fromUnitCode} = {formatQuantity(rule.factor)} {rule.toUnitCode}</Td>
                    <Td align="right"><button type="button" className={buttonSecondary} onClick={() => remove(rule)}>Remove</button></Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <form onSubmit={add} noValidate className="grid max-w-3xl gap-4 rounded-xl border border-stone-200 bg-white p-5 shadow-sm sm:grid-cols-[1fr_1fr_1fr_auto] sm:items-end">
            <Field label="From unit">
              <select className={inputClass} value={form.from} onChange={(e) => setForm({ ...form, from: e.target.value })}>
                <option value="">Select…</option>
                {units.data?.map((u) => <option key={u.id} value={u.id}>{u.code}</option>)}
              </select>
            </Field>
            <Field label="Equals (factor)">
              <input type="number" min="0" step="0.000001" className={inputClass} value={form.factor} onChange={(e) => setForm({ ...form, factor: e.target.value })} />
            </Field>
            <Field label="To unit">
              <select className={inputClass} value={form.to} onChange={(e) => setForm({ ...form, to: e.target.value })}>
                <option value="">Select…</option>
                {units.data?.map((u) => <option key={u.id} value={u.id}>{u.code}</option>)}
              </select>
            </Field>
            <button type="submit" className={buttonPrimary}>Add rule</button>
          </form>
          <p className="text-xs text-stone-500">Stock unit for this item: {selected.unitCode}. One of the two units must be the stock unit.</p>
        </>
      )}
    </div>
  );
}
