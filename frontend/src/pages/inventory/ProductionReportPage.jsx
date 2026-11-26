import { useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDateTime, formatMoney, formatQuantity, formatDate } from '../../utils/format';
import { ROLES } from '../../config/roles';
import { Field, Td, Th, buttonPrimary, cardClass, inputClass, useBanner, useLoader } from './common';
import { VarianceCell } from './ProductionRunsPage';

/** Yield and consumption by product over completed runs, with the flagged runs. */
export default function ProductionReportPage() {
  const { hasAnyRole } = useAuth();
  const isAdmin = hasAnyRole([ROLES.ADMIN]);
  const [range, setRange] = useState({ from: '', to: '' });
  const [applied, setApplied] = useState({ from: '', to: '' });
  const banner = useBanner();

  const report = useLoader(async () => {
    const params = {};
    if (applied.from) params.from = applied.from;
    if (applied.to) params.to = applied.to;
    return (await apiClient.get('/production-runs/report', { params })).data;
  }, [applied.from, applied.to]);

  const settings = useLoader(async () => (await apiClient.get('/production-settings')).data, []);

  const data = report.data;

  return (
    <section className="space-y-6">
      <PageHeader
        title="Production report"
        description="Completed runs only. Yield is actual good output against expected output. Consumption is actual issue against plan."
      />

      {banner.view}

      <form
        className="flex flex-wrap items-end gap-4"
        onSubmit={(event) => {
          event.preventDefault();
          setApplied(range);
        }}
      >
        <Field label="From">
          <input type="date" className={inputClass} value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} />
        </Field>
        <Field label="To">
          <input type="date" className={inputClass} value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} />
        </Field>
        <button type="submit" className={buttonPrimary}>Apply</button>
      </form>

      {report.error && <Alert tone="error">{report.error}</Alert>}
      {report.loading && <Spinner label="Building report" />}

      {data && (
        <>
          <div className="grid gap-4 sm:grid-cols-3">
            <div className={cardClass}>
              <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">Completed runs</p>
              <p className="mt-2 text-2xl font-semibold text-stone-900">{data.runCount}</p>
            </div>
            <div className={cardClass}>
              <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">Runs with alerts</p>
              <p className={`mt-2 text-2xl font-semibold ${data.flaggedRunCount ? 'text-rose-700' : 'text-stone-900'}`}>{data.flaggedRunCount}</p>
            </div>
            <div className={cardClass}>
              <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">Products</p>
              <p className="mt-2 text-2xl font-semibold text-stone-900">{data.products.length}</p>
            </div>
          </div>

          {data.products.length === 0 && (
            <p className="rounded-lg border border-dashed border-stone-300 bg-white px-4 py-10 text-center text-sm text-stone-500">
              No completed runs in this period.
            </p>
          )}

          {data.products.map((product) => (
            <div key={product.productId} className="space-y-3">
              <h2 className="text-base font-semibold text-stone-900">
                {product.productSku} – {product.productName}
                <span className="ml-3 text-sm font-normal text-stone-600">
                  {product.runCount} run(s) · expected {formatQuantity(product.expectedOutput)} · good {formatQuantity(product.goodOutput)} ·
                  yield <VarianceCell value={product.yieldVariancePct} alert={Math.abs(Number(product.yieldVariancePct)) > Number(settings.data?.yieldTolerancePct ?? 3)} />
                  {product.costPerGoodUnit != null && ` · ${formatMoney(product.costPerGoodUnit)} expense per good unit`}
                </span>
              </h2>
              <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
                <table className="min-w-full divide-y divide-stone-200 text-sm">
                  <thead className="bg-stone-50">
                    <tr>
                      <Th>Material</Th>
                      <Th align="right">Planned</Th>
                      <Th align="right">Actual issued</Th>
                      <Th align="right">Damaged (wastage)</Th>
                      <Th align="right">Consumption variance</Th>
                      <Th align="right">Runs with alert</Th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-stone-100">
                    {product.materials.map((material) => (
                      <tr key={`${material.itemType}-${material.itemId}`}>
                        <Td>{material.itemCode} – {material.itemName}</Td>
                        <Td align="right">{formatQuantity(material.plannedTotal)} {material.unitCode}</Td>
                        <Td align="right">{formatQuantity(material.actualIssuedTotal)} {material.unitCode}</Td>
                        <Td align="right">{formatQuantity(material.damagedTotal)} {material.unitCode}</Td>
                        <Td align="right"><VarianceCell value={material.consumptionVariancePct} alert={material.alertRuns > 0} /></Td>
                        <Td align="right">{material.alertRuns}</Td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          ))}

          {data.flaggedRuns.length > 0 && (
            <div className="space-y-3">
              <h2 className="text-base font-semibold text-stone-900">Runs with alerts</h2>
              <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
                <table className="min-w-full divide-y divide-stone-200 text-sm">
                  <thead className="bg-stone-50">
                    <tr>
                      <Th>Run</Th>
                      <Th>Product</Th>
                      <Th>Date</Th>
                      <Th align="right">Yield</Th>
                      <Th>Consumption alerts</Th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-stone-100">
                    {data.flaggedRuns.map((run) => (
                      <tr key={run.runId}>
                        <Td>{run.runNo}</Td>
                        <Td>{run.productSku}</Td>
                        <Td>{formatDate(run.runDate)}</Td>
                        <Td align="right"><VarianceCell value={run.yieldVariancePct} alert={run.yieldAlert} /></Td>
                        <Td>{run.consumptionAlerts.length ? run.consumptionAlerts.join(', ') : '—'}</Td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <p className="text-sm text-stone-600">
                Open a run from the <Link to="/inventory/production" className="font-medium text-orange-700 hover:underline">production runs</Link> page for its lines.
              </p>
            </div>
          )}
        </>
      )}

      <ToleranceCard settings={settings} isAdmin={isAdmin} onSaved={() => settings.reload()} banner={banner} />
    </section>
  );
}

/** Tolerances. Changing them affects only runs planned after the change. */
function ToleranceCard({ settings, isAdmin, onSaved, banner }) {
  const [form, setForm] = useState(null);
  const [saving, setSaving] = useState(false);
  const current = settings.data;

  if (settings.error) return <Alert tone="error">{settings.error}</Alert>;
  if (!current) return null;

  const values = form ?? { consumption: String(current.consumptionTolerancePct), yield: String(current.yieldTolerancePct) };

  const submit = async (event) => {
    event.preventDefault();
    setSaving(true);
    try {
      await apiClient.put('/production-settings', {
        consumptionTolerancePct: Number(values.consumption),
        yieldTolerancePct: Number(values.yield),
      });
      setForm(null);
      banner.succeed('Tolerances saved. They apply to runs planned from now on.');
      onSaved();
    } catch (error) {
      banner.fail(toApiError(error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} className={`${cardClass} space-y-4`}>
      <div>
        <h2 className="text-base font-semibold text-stone-900">Variance tolerances</h2>
        <p className="text-sm text-stone-600">
          A variance above the tolerance, either way, raises an alert. Last changed by {current.updatedBy ?? 'the system'}
          {current.updatedAt ? ` on ${formatDateTime(current.updatedAt)}` : ''}.
        </p>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Consumption tolerance (%)">
          <input type="number" min="0" max="100" step="0.01" disabled={!isAdmin} className={inputClass} value={values.consumption} onChange={(e) => setForm({ ...values, consumption: e.target.value })} />
        </Field>
        <Field label="Yield tolerance (%)">
          <input type="number" min="0" max="100" step="0.01" disabled={!isAdmin} className={inputClass} value={values.yield} onChange={(e) => setForm({ ...values, yield: e.target.value })} />
        </Field>
      </div>
      {isAdmin && (
        <div>
          <button type="submit" disabled={saving || !form} className={buttonPrimary}>{saving ? 'Saving…' : 'Save tolerances'}</button>
        </div>
      )}
    </form>
  );
}
