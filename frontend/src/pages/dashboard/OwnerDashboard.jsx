import { useCallback, useEffect, useState } from 'react';
import {
  Bar, BarChart, Cell, CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDate, formatMoney, formatQuantity, todayIso } from '../../utils/format';
import { buttonSecondary, cardClass, inputClass, Field } from '../inventory/common';

/*
 * Owner dashboard. Every number comes from GET /api/dashboard, which the server aggregates. The screen only formats.
 * Colours follow the NEXORA palette: orange for the main series, stone for the rest, rose for alerts.
 */

const COLOURS = {
  primary: '#ea580c',
  secondary: '#78716c',
  positive: '#059669',
  warning: '#d97706',
  alert: '#e11d48',
  muted: '#d6d3d1',
};

const AGEING_COLOURS = [COLOURS.positive, COLOURS.warning, '#ea580c', COLOURS.alert, '#9f1239'];

const PRESETS = [
  ['this-month', 'This month'],
  ['last-month', 'Last month'],
  ['last-3-months', 'Last 3 months'],
  ['this-fy', 'This financial year'],
  ['custom', 'Custom'],
];

/** Date range for a preset, in local days (matches the business day used by the server). */
function presetRange(preset) {
  const now = new Date();
  const y = now.getFullYear();
  const m = now.getMonth();
  const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  switch (preset) {
    case 'last-month': return [iso(new Date(y, m - 1, 1)), iso(new Date(y, m, 0))];
    case 'last-3-months': return [iso(new Date(y, m - 2, 1)), todayIso()];
    case 'this-fy': return [iso(m >= 3 ? new Date(y, 3, 1) : new Date(y - 1, 3, 1)), todayIso()];
    default: return [iso(new Date(y, m, 1)), todayIso()];
  }
}

const compactMoney = (value) => `₹${new Intl.NumberFormat('en-IN', { notation: 'compact', maximumFractionDigits: 1 }).format(Number(value) || 0)}`;

const monthLabel = (key) => new Date(`${key}-01T00:00:00`).toLocaleDateString('en-IN', { month: 'short', year: '2-digit' });

export default function OwnerDashboard() {
  const [preset, setPreset] = useState('this-month');
  const [range, setRange] = useState(() => presetRange('this-month'));
  const [state, setState] = useState({ loading: true, data: null, error: '', updatedAt: null });

  const load = useCallback(async (from, to) => {
    setState((current) => ({ ...current, loading: true, error: '' }));
    try {
      const { data } = await apiClient.get('/dashboard', { params: { from, to } });
      setState({ loading: false, data, error: '', updatedAt: new Date() });
    } catch (error) {
      setState((current) => ({ ...current, loading: false, error: toApiError(error).message }));
    }
  }, []);

  useEffect(() => {
    load(range[0], range[1]);
  }, [load, range]);

  const choose = (next) => {
    setPreset(next);
    if (next !== 'custom') setRange(presetRange(next));
  };

  const setCustom = (index, value) => {
    setPreset('custom');
    setRange((current) => current.map((v, i) => (i === index ? value : v)));
  };

  const d = state.data;

  return (
    <section className="space-y-6">
      <PageHeader
        title="Owner dashboard"
        description="Orders, sales, receivables, stock, production and alerts across the business. Period cards and charts follow the date filter. Today's orders and today's production always show today."
        actions={(
          <button type="button" className={buttonSecondary} onClick={() => load(range[0], range[1])} disabled={state.loading}>
            {state.loading ? 'Refreshing…' : 'Refresh'}
          </button>
        )}
      />

      <div className={`${cardClass} flex flex-wrap items-end gap-3`}>
        <Field label="Period">
          <select className={inputClass} value={preset} onChange={(e) => choose(e.target.value)}>
            {PRESETS.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </Field>
        <Field label="From">
          <input type="date" className={inputClass} value={range[0]} onChange={(e) => setCustom(0, e.target.value)} />
        </Field>
        <Field label="To">
          <input type="date" className={inputClass} value={range[1]} onChange={(e) => setCustom(1, e.target.value)} />
        </Field>
        <p className="pb-2 text-xs text-stone-500">
          {state.updatedAt ? `Updated ${state.updatedAt.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' })}` : ''}
        </p>
      </div>

      {state.error && <Alert tone="error">{state.error}</Alert>}
      {state.loading && !d && <Spinner label="Loading dashboard" />}

      {d && (
        <>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <Card label="Today's orders" value={`${d.cards.todaysOrders.count}`}
              detail={`${formatMoney(d.cards.todaysOrders.value)} · ${d.cards.todaysOrders.awaitingApproval} awaiting approval`} />
            <Card label="Sales in period" value={formatMoney(d.cards.sales.net)}
              detail={`Invoiced ${formatMoney(d.cards.sales.invoiced)} · credited ${formatMoney(d.cards.sales.credited)}`} />
            <Card label="Total outstanding" value={formatMoney(d.cards.outstanding.total)}
              detail={`Overdue ${formatMoney(d.cards.outstanding.overdue)} · ${d.cards.outstanding.customersWithBalance} customers`}
              tone={Number(d.cards.outstanding.overdue) > 0 ? 'warn' : undefined} />
            <Card label="Raw material stock" value={formatMoney(d.cards.stockValue.raw)}
              detail={`Packaging ${formatMoney(d.cards.stockValue.packaging)} · valued at weighted average`} />
            <Card label="Finished goods available" value={formatQuantity(d.cards.finishedGoods.units)}
              detail={`${d.cards.finishedGoods.productsWithStock} products in stock · ${d.cards.finishedGoods.productsShort} short of orders`}
              tone={d.cards.finishedGoods.productsShort > 0 ? 'alert' : undefined} />
            <Card label="Today's production" value={`${formatQuantity(d.cards.todaysProduction.goodOutput)} packets`}
              detail={`${d.cards.todaysProduction.runsCompleted} completed · ${d.cards.todaysProduction.runsOpen} open · expected ${formatQuantity(d.cards.todaysProduction.expectedOutput)}`} />
            <Card label="Production variance alerts" value={`${d.cards.varianceAlerts}`}
              detail="Flagged runs in the period, outside yield or consumption tolerance"
              tone={d.cards.varianceAlerts > 0 ? 'alert' : undefined} />
            <Card label="Low stock alerts" value={`${d.cards.lowStockAlerts}`}
              detail="Materials at or below their reorder level"
              tone={d.cards.lowStockAlerts > 0 ? 'warn' : undefined} />
          </div>

          <div className="grid gap-6 lg:grid-cols-2">
            <ChartCard title="Monthly sales trend" note="Invoiced, credited and net, last 12 months">
              <LineChart data={d.charts.monthlySales.map((p) => ({ ...p, label: monthLabel(p.month) }))}>
                <CartesianGrid strokeDasharray="3 3" stroke={COLOURS.muted} />
                <XAxis dataKey="label" fontSize={12} />
                <YAxis tickFormatter={compactMoney} fontSize={12} width={70} />
                <Tooltip formatter={(v) => formatMoney(v)} />
                <Legend />
                <Line type="monotone" dataKey="invoiced" name="Invoiced" stroke={COLOURS.secondary} dot={false} />
                <Line type="monotone" dataKey="net" name="Net" stroke={COLOURS.primary} strokeWidth={2} dot={false} />
              </LineChart>
            </ChartCard>

            <ChartCard title="Revenue versus production cost" note="Net sales against the cost of completed runs, last 12 months">
              <BarChart data={d.charts.revenueVsCost.map((p) => ({ ...p, label: monthLabel(p.month) }))}>
                <CartesianGrid strokeDasharray="3 3" stroke={COLOURS.muted} />
                <XAxis dataKey="label" fontSize={12} />
                <YAxis tickFormatter={compactMoney} fontSize={12} width={70} />
                <Tooltip formatter={(v) => formatMoney(v)} />
                <Legend />
                <Bar dataKey="revenue" name="Net sales" fill={COLOURS.primary} />
                <Bar dataKey="productionCost" name="Production cost" fill={COLOURS.secondary} />
              </BarChart>
            </ChartCard>

            <ChartCard title="Production output" note="Expected and good packets, completed runs, last 12 months">
              <BarChart data={d.charts.productionOutput.map((p) => ({ ...p, label: monthLabel(p.month) }))}>
                <CartesianGrid strokeDasharray="3 3" stroke={COLOURS.muted} />
                <XAxis dataKey="label" fontSize={12} />
                <YAxis fontSize={12} width={60} />
                <Tooltip formatter={(v) => formatQuantity(v)} />
                <Legend />
                <Bar dataKey="expected" name="Expected" fill={COLOURS.muted} />
                <Bar dataKey="good" name="Good" fill={COLOURS.primary} />
              </BarChart>
            </ChartCard>

            <ChartCard title="Product-wise sales" note="Invoiced value by product in the period, largest first">
              <BarChart data={d.charts.productSales} layout="vertical" margin={{ left: 20 }}>
                <CartesianGrid strokeDasharray="3 3" stroke={COLOURS.muted} />
                <XAxis type="number" tickFormatter={compactMoney} fontSize={12} />
                <YAxis type="category" dataKey="sku" fontSize={12} width={90} />
                <Tooltip formatter={(v) => formatMoney(v)} />
                <Bar dataKey="value" name="Invoiced value" fill={COLOURS.primary} />
              </BarChart>
            </ChartCard>

            <ChartCard title="Material consumption" note="Material cost of completed runs in the period, largest first">
              <BarChart data={d.charts.materialConsumption} layout="vertical" margin={{ left: 20 }}>
                <CartesianGrid strokeDasharray="3 3" stroke={COLOURS.muted} />
                <XAxis type="number" tickFormatter={compactMoney} fontSize={12} />
                <YAxis type="category" dataKey="name" fontSize={12} width={120} />
                <Tooltip formatter={(v) => formatMoney(v)} />
                <Bar dataKey="cost" name="Material cost" fill={COLOURS.secondary} />
              </BarChart>
            </ChartCard>

            <ChartCard title="Outstanding receivables" note="Balance by days past due, as of the end of the period">
              <BarChart data={d.charts.receivablesAgeing}>
                <CartesianGrid strokeDasharray="3 3" stroke={COLOURS.muted} />
                <XAxis dataKey="bucket" fontSize={12} />
                <YAxis tickFormatter={compactMoney} fontSize={12} width={70} />
                <Tooltip formatter={(v) => formatMoney(v)} />
                <Bar dataKey="amount" name="Outstanding">
                  {d.charts.receivablesAgeing.map((entry, i) => (
                    <Cell key={entry.bucket} fill={AGEING_COLOURS[i]} />
                  ))}
                </Bar>
              </BarChart>
            </ChartCard>
          </div>

          <div className="grid gap-6 xl:grid-cols-2">
            <AlertPanel title="Low raw material stock" group={d.alerts.lowStock} empty="All materials are above their reorder level.">
              {(item) => (
                <Row key={`${item.kind}-${item.code}`} left={`${item.code} – ${item.name}`}
                  right={`${formatQuantity(item.balance)} ${item.unit} of ${formatQuantity(item.reorderLevel)} reorder`} />
              )}
            </AlertPanel>

            <AlertPanel title="Insufficient finished goods" group={d.alerts.insufficientFinishedGoods}
              empty="Stock covers every open order.">
              {(item) => (
                <Row key={item.sku} left={`${item.sku} – ${item.name}`}
                  right={`${formatQuantity(item.balance)} in stock, ${formatQuantity(item.openDemand)} needed`} />
              )}
            </AlertPanel>

            <AlertPanel title="Production yield variance" group={d.alerts.yieldVariance} empty="No flagged runs in this period.">
              {(item) => (
                <Row key={item.runNo} left={`${item.runNo} · ${item.sku} · ${formatDate(item.runDate)}`}
                  right={`${formatQuantity(item.goodOutput)} good of ${formatQuantity(item.expectedOutput)} (${item.yieldVariancePct ?? '—'}%)`} />
              )}
            </AlertPanel>

            <AlertPanel title="Excess material consumption" group={d.alerts.excessConsumption} empty="No material issued above plan.">
              {(item) => (
                <Row key={`${item.runNo}-${item.material}`} left={`${item.runNo} · ${item.material}`}
                  right={`${formatQuantity(item.actual)} of ${formatQuantity(item.planned)} ${item.unit} (${item.variancePct ?? '—'}%)`} />
              )}
            </AlertPanel>

            <AlertPanel title="Pending orders" group={d.alerts.pendingOrders} empty="No orders waiting for approval.">
              {(item) => (
                <Row key={item.orderNo} left={`${item.orderNo} · ${item.customer}`}
                  right={`${formatMoney(item.value)} · ${formatDate(item.orderDate)}`} />
              )}
            </AlertPanel>

            <AlertPanel title="Outstanding payments" group={d.alerts.outstandingPayments} empty="No customer is past due.">
              {(item) => (
                <Row key={item.customer} left={item.customer}
                  right={`${formatMoney(item.overdue)} overdue · up to ${item.maxDaysOverdue} days`} />
              )}
            </AlertPanel>
          </div>
        </>
      )}
    </section>
  );
}


function Card({ label, value, detail, tone }) {
  const border = tone === 'alert' ? 'border-rose-200' : tone === 'warn' ? 'border-amber-200' : 'border-stone-200';
  return (
    <div className={`rounded-xl border bg-white p-5 shadow-sm ${border}`}>
      <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">{label}</p>
      <p className="mt-2 text-2xl font-semibold text-stone-900">{value}</p>
      <p className="mt-1 text-xs text-stone-600">{detail}</p>
    </div>
  );
}

function ChartCard({ title, note, children }) {
  return (
    <div className={`${cardClass} min-w-0`}>
      <h2 className="text-sm font-semibold text-stone-900">{title}</h2>
      <p className="mb-3 text-xs text-stone-500">{note}</p>
      <div className="h-72 w-full">
        <ResponsiveContainer width="100%" height="100%">{children}</ResponsiveContainer>
      </div>
    </div>
  );
}

function AlertPanel({ title, group, empty, children }) {
  return (
    <div className={cardClass}>
      <div className="mb-3 flex items-center justify-between gap-2">
        <h2 className="text-sm font-semibold text-stone-900">{title}</h2>
        <span className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${group.count > 0 ? 'bg-rose-50 text-rose-800 ring-1 ring-inset ring-rose-200' : 'bg-stone-100 text-stone-600'}`}>
          {group.count}
        </span>
      </div>
      {group.count === 0 && <p className="text-sm text-stone-500">{empty}</p>}
      {group.items.length > 0 && (
        <ul className="divide-y divide-stone-100">
          {group.items.map((item) => children(item))}
        </ul>
      )}
      {group.count > group.items.length && (
        <p className="mt-2 text-xs text-stone-500">Showing {group.items.length} of {group.count}.</p>
      )}
    </div>
  );
}

function Row({ left, right }) {
  return (
    <li className="flex flex-col gap-1 py-2 text-sm sm:flex-row sm:items-center sm:justify-between">
      <span className="font-medium text-stone-800">{left}</span>
      <span className="text-stone-600">{right}</span>
    </li>
  );
}


