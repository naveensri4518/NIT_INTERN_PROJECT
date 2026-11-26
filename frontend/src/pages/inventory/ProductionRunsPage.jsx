import { useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import { formatDate, formatMoney, formatQuantity, todayIso } from '../../utils/format';
import { ROLES } from '../../config/roles';
import {
  EmptyRow, Field, Td, Th, buttonPrimary, buttonSecondary, inputClass, rowsOf, useBanner, useLoader,
} from './common';

/** Shows a variance percentage. Values past the tolerance are highlighted. */
export function VarianceCell({ value, alert }) {
  if (value == null) return <span className="text-stone-400">—</span>;
  const number = Number(value);
  const text = `${number > 0 ? '+' : ''}${number.toFixed(2)}%`;
  return (
    <span className={alert ? 'font-semibold text-rose-700' : 'text-stone-700'}>
      {text}{alert && <span className="ml-1 rounded bg-rose-50 px-1.5 text-xs text-rose-800 ring-1 ring-inset ring-rose-200">Alert</span>}
    </span>
  );
}

/**
 * Production runs. Planning moves no stock. Completing a run posts the actual issues, damaged units, good output and
 * expenses in one step. A completed run is final, and the backend refuses to post it again.
 */
export default function ProductionRunsPage() {
  const { hasAnyRole } = useAuth();
  const canWrite = hasAnyRole([ROLES.ADMIN, ROLES.PRODUCTION]);
  const [showPlan, setShowPlan] = useState(false);
  const [completing, setCompleting] = useState(null);
  const [selected, setSelected] = useState(null);
  const [filters, setFilters] = useState({ status: '', flaggedOnly: false });
  const banner = useBanner();

  const runs = useLoader(async () => {
    const params = { size: 100 };
    if (filters.status) params.status = filters.status;
    if (filters.flaggedOnly) params.flaggedOnly = true;
    return (await apiClient.get('/production-runs', { params })).data;
  }, [filters.status, filters.flaggedOnly]);

  const boms = useLoader(async () => {
    const { data } = await apiClient.get('/boms', { params: { status: 'ACTIVE', size: 200 } });
    return rowsOf(data);
  }, []);

  const act = async (request, success) => {
    try {
      await request();
      banner.succeed(success);
      runs.reload();
    } catch (error) {
      banner.fail(error);
    }
  };

  const cancel = (row) => {
    if (!window.confirm(`Cancel ${row.runNo}? No stock has moved for an open run.`)) return;
    act(() => apiClient.post(`/production-runs/${row.id}/cancel`), `${row.runNo} cancelled.`);
  };

  const rows = rowsOf(runs.data);

  return (
    <section className="space-y-6">
      <PageHeader
        title="Production runs"
        description="Plan a batch from an active BOM, check the material, then record what was actually used and made."
      />

      {banner.view}
      {runs.error && <Alert tone="error">{runs.error}</Alert>}
      {boms.error && <Alert tone="error">{boms.error}</Alert>}

      <div className="flex flex-wrap items-end gap-4">
        {canWrite && !showPlan && (
          <button type="button" className={buttonPrimary} onClick={() => setShowPlan(true)} disabled={boms.loading}>Plan a run</button>
        )}
        <Field label="Status">
          <select className={inputClass} value={filters.status} onChange={(e) => setFilters({ ...filters, status: e.target.value })}>
            <option value="">All</option>
            <option value="PLANNED">Planned</option>
            <option value="COMPLETED">Completed</option>
            <option value="CANCELLED">Cancelled</option>
          </select>
        </Field>
        <label className="flex items-center gap-2 pb-2 text-sm">
          <input type="checkbox" checked={filters.flaggedOnly} onChange={(e) => setFilters({ ...filters, flaggedOnly: e.target.checked })} className="h-4 w-4 rounded border-stone-300" />
          Only runs with alerts
        </label>
      </div>

      {canWrite && showPlan && (
        <PlanRunForm
          boms={boms.data ?? []}
          onCancel={() => setShowPlan(false)}
          onSaved={(runNo) => {
            setShowPlan(false);
            banner.succeed(`${runNo} planned.`);
            runs.reload();
          }}
        />
      )}

      {completing && (
        <CompleteRunForm
          run={completing}
          onCancel={() => setCompleting(null)}
          onDone={(message) => {
            setCompleting(null);
            banner.succeed(message);
            runs.reload();
          }}
          onError={(error) => banner.fail(error)}
        />
      )}

      {runs.loading && <Spinner label="Loading runs" />}

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Run</Th>
              <Th>Product</Th>
              <Th>BOM</Th>
              <Th>Date</Th>
              <Th>Supervisor</Th>
              <Th align="right">Expected</Th>
              <Th align="right">Good</Th>
              <Th align="right">Yield</Th>
              <Th>Status</Th>
              {canWrite && <Th align="right">Actions</Th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {rows.length === 0 && !runs.loading && <EmptyRow colSpan={canWrite ? 10 : 9} text="No production runs match." />}
            {rows.map((row) => {
              const open = row.status === 'PLANNED' || row.status === 'IN_PROGRESS';
              return (
                <tr key={row.id} className={`hover:bg-stone-50/70 ${selected?.id === row.id ? 'bg-orange-50/50' : ''}`}>
                  <Td>
                    <button type="button" className="font-medium text-orange-700 hover:underline" onClick={() => setSelected(row)}>{row.runNo}</button>
                    {row.flagged && <span className="ml-2 rounded-full bg-rose-50 px-2 text-xs text-rose-800 ring-1 ring-inset ring-rose-200">Flagged</span>}
                  </Td>
                  <Td>{row.productSku}</Td>
                  <Td>v{row.bomVersion}</Td>
                  <Td>{formatDate(row.runDate)}</Td>
                  <Td>{row.supervisorName ?? '—'}</Td>
                  <Td align="right">{formatQuantity(row.expectedOutput)}</Td>
                  <Td align="right">{row.goodOutput == null ? '—' : formatQuantity(row.goodOutput)}</Td>
                  <Td align="right"><VarianceCell value={row.yieldVariancePct} alert={row.yieldAlert} /></Td>
                  <Td><StatusBadge status={row.status} /></Td>
                  {canWrite && (
                    <Td align="right">
                      {open && (
                        <div className="flex justify-end gap-2">
                          <button type="button" className={buttonSecondary} onClick={() => setCompleting(row)}>Complete</button>
                          <button type="button" className={buttonSecondary} onClick={() => cancel(row)}>Cancel</button>
                        </div>
                      )}
                    </Td>
                  )}
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      {selected && <RunDetail runId={selected.id} onClose={() => setSelected(null)} />}
    </section>
  );
}

function RunDetail({ runId, onClose }) {
  const run = useLoader(async () => (await apiClient.get(`/production-runs/${runId}`)).data, [runId]);
  const data = run.data;
  if (run.loading) return <Spinner label="Loading run" />;
  if (run.error) return <Alert tone="error">{run.error}</Alert>;
  if (!data) return null;

  return (
    <div className="space-y-4 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      <div className="flex items-start justify-between">
        <div>
          <h2 className="text-base font-semibold text-stone-900">{data.runNo} – {data.productSku} {data.productName}</h2>
          <p className="text-sm text-stone-600">
            BOM version {data.bomVersion} · {formatQuantity(data.batchCount)} batch(es) · run on {formatDate(data.runDate)}
            {data.supervisorName ? ` · supervisor ${data.supervisorName}` : ''}
          </p>
          <p className="mt-1 text-sm text-stone-600">
            Tolerance: consumption {data.consumptionTolerancePct}%, yield {data.yieldTolerancePct}%
          </p>
        </div>
        <button type="button" className={buttonSecondary} onClick={onClose}>Close</button>
      </div>

      <div className="grid gap-4 text-sm sm:grid-cols-4">
        <div><span className="block text-stone-500">Expected output</span>{formatQuantity(data.expectedOutput)}</div>
        <div><span className="block text-stone-500">Good output</span>{data.goodOutput == null ? '—' : formatQuantity(data.goodOutput)}</div>
        <div><span className="block text-stone-500">Yield variance</span><VarianceCell value={data.yieldVariancePct} alert={data.yieldAlert} /></div>
        <div>
          <span className="block text-stone-500">Overheads per good unit</span>
          {data.costPerGoodUnit == null ? '—' : formatMoney(data.costPerGoodUnit)}
          {data.labourExpense != null && data.status === 'COMPLETED' && (
            <span className="block text-xs text-stone-500">Labour {formatMoney(data.labourExpense)} · Gas {formatMoney(data.gasPowerExpense)} · Electricity {formatMoney(data.electricityExpense)} · Other {formatMoney(data.otherOverheadExpense)}</span>
          )}
        </div>
      </div>

      <div className="overflow-x-auto rounded-lg border border-stone-200">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Material</Th>
              <Th align="right">Standard</Th>
              <Th align="right">Planned</Th>
              <Th align="right">Actual issued</Th>
              <Th align="right">Damaged</Th>
              <Th align="right">Used for good output</Th>
              <Th align="right">Variance</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {data.lines.map((line) => (
              <tr key={line.id}>
                <Td>{line.itemCode} – {line.itemName} ({line.unitCode})</Td>
                <Td align="right">{formatQuantity(line.standardQuantity)}</Td>
                <Td align="right">{formatQuantity(line.plannedQuantity)}</Td>
                <Td align="right">{line.actualIssuedQuantity == null ? '—' : formatQuantity(line.actualIssuedQuantity)}</Td>
                <Td align="right">{line.damagedQuantity == null ? '—' : formatQuantity(line.damagedQuantity)}</Td>
                <Td align="right">{line.consumedQuantity == null ? '—' : formatQuantity(line.consumedQuantity)}</Td>
                <Td align="right"><VarianceCell value={line.consumptionVariancePct} alert={line.consumptionAlert} /></Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}

function PlanRunForm({ boms, onCancel, onSaved }) {
  const [bomId, setBomId] = useState('');
  const [batchCount, setBatchCount] = useState('1');
  const [runDate, setRunDate] = useState(todayIso());
  const [supervisor, setSupervisor] = useState('');
  const [preview, setPreview] = useState({ loading: false, data: null, error: '' });
  const [errors, setErrors] = useState({});
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');

  useEffect(() => {
    if (!bomId || !(Number(batchCount) > 0)) {
      setPreview({ loading: false, data: null, error: '' });
      return undefined;
    }
    let active = true;
    setPreview((current) => ({ ...current, loading: true, error: '' }));
    apiClient.get('/production-runs/preview', { params: { bomId, batchCount } })
      .then(({ data }) => active && setPreview({ loading: false, data, error: '' }))
      .catch((error) => active && setPreview({ loading: false, data: null, error: toApiError(error).message }));
    return () => {
      active = false;
    };
  }, [bomId, batchCount]);

  const submit = async (event) => {
    event.preventDefault();
    const problems = {};
    if (!bomId) problems.bomId = 'Choose an active BOM.';
    if (!(Number(batchCount) > 0)) problems.batchCount = 'Enter a batch count above zero.';
    if (!runDate) problems.runDate = 'Choose a date.';
    setErrors(problems);
    setMessage('');
    if (Object.keys(problems).length) return;

    setSaving(true);
    try {
      const { data } = await apiClient.post('/production-runs', {
        bomId: Number(bomId),
        batchCount: Number(batchCount),
        runDate,
        supervisorName: supervisor.trim() || null,
      });
      onSaved(data.runNo);
    } catch (error) {
      setMessage(toApiError(error).message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="space-y-4 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      <h2 className="text-base font-semibold text-stone-900">Plan a production run</h2>
      {message && <Alert tone="error">{message}</Alert>}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Field label="Active BOM">
          <select className={inputClass} value={bomId} onChange={(e) => setBomId(e.target.value)}>
            <option value="">Select…</option>
            {boms.map((bom) => (
              <option key={bom.id} value={bom.id}>{bom.productSku} – version {bom.version} (batch {formatQuantity(bom.batchOutputQuantity)})</option>
            ))}
          </select>
          {errors.bomId && <span className="text-xs text-rose-700">{errors.bomId}</span>}
        </Field>
        <Field label="Batches" hint="One batch is one BOM batch">
          <input type="number" min="0" step="0.001" className={inputClass} value={batchCount} onChange={(e) => setBatchCount(e.target.value)} />
          {errors.batchCount && <span className="text-xs text-rose-700">{errors.batchCount}</span>}
        </Field>
        <Field label="Run date">
          <input type="date" className={inputClass} value={runDate} onChange={(e) => setRunDate(e.target.value)} />
          {errors.runDate && <span className="text-xs text-rose-700">{errors.runDate}</span>}
        </Field>
        <Field label="Supervisor">
          <input className={inputClass} maxLength={120} value={supervisor} onChange={(e) => setSupervisor(e.target.value)} />
        </Field>
      </div>

      {preview.loading && <Spinner label="Checking materials" />}
      {preview.error && <Alert tone="error">{preview.error}</Alert>}
      {preview.data && (
        <div className="space-y-2">
          <p className="text-sm text-stone-700">
            Expected output {formatQuantity(preview.data.expectedOutput)}. {preview.data.sufficient
              ? 'Stock covers the planned consumption.'
              : 'Some materials are short. The run can be planned, but it cannot be completed until stock is in.'}
          </p>
          <div className="overflow-x-auto rounded-lg border border-stone-200">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Material</Th>
                  <Th align="right">Standard</Th>
                  <Th align="right">Planned</Th>
                  <Th align="right">On hand</Th>
                  <Th align="right">Shortage</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {preview.data.lines.map((line) => (
                  <tr key={`${line.itemType}-${line.itemId}`} className={Number(line.shortageQuantity) > 0 ? 'bg-rose-50/60' : ''}>
                    <Td>{line.itemCode} – {line.itemName}</Td>
                    <Td align="right">{formatQuantity(line.standardQuantity)} {line.unitCode}</Td>
                    <Td align="right">{formatQuantity(line.plannedQuantity)} {line.unitCode}</Td>
                    <Td align="right">{formatQuantity(line.availableQuantity)} {line.unitCode}</Td>
                    <Td align="right" className={Number(line.shortageQuantity) > 0 ? 'font-semibold text-rose-700' : ''}>
                      {Number(line.shortageQuantity) > 0 ? `${formatQuantity(line.shortageQuantity)} ${line.unitCode}` : '—'}
                    </Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <div className="flex justify-end gap-2">
        <button type="button" className={buttonSecondary} onClick={onCancel} disabled={saving}>Cancel</button>
        <button type="submit" className={buttonPrimary} disabled={saving}>{saving ? 'Planning…' : 'Plan run'}</button>
      </div>
    </form>
  );
}

/** Records what was actually used and made. Each material starts at the planned quantity. */
function CompleteRunForm({ run, onCancel, onDone, onError }) {
  const detail = useLoader(async () => (await apiClient.get(`/production-runs/${run.id}`)).data, [run.id]);
  const [good, setGood] = useState('');
  const [labour, setLabour] = useState('0');
  const [gasPower, setGasPower] = useState('0');
  const [electricity, setElectricity] = useState('0');
  const [otherOverhead, setOtherOverhead] = useState('0');
  const [actuals, setActuals] = useState({});
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!detail.data) return;
    setActuals(Object.fromEntries(detail.data.lines.map((line) => [line.id, {
      issued: String(line.plannedQuantity),
      damaged: '0',
    }])));
    setGood(String(detail.data.expectedOutput));
  }, [detail.data]);

  const setActual = (lineId, key, value) => setActuals((current) => ({
    ...current,
    [lineId]: { ...current[lineId], [key]: value },
  }));

  const submit = async (event) => {
    event.preventDefault();
    setMessage('');
    const lines = detail.data.lines.map((line) => ({
      lineId: line.id,
      actualIssued: Number(actuals[line.id]?.issued),
      damagedQuantity: Number(actuals[line.id]?.damaged),
    }));
    const bad = lines.find((line) => !(line.actualIssued >= 0) || !(line.damagedQuantity >= 0) || line.damagedQuantity > line.actualIssued);
    if (bad) {
      setMessage('Enter an issue for every material, with damaged not above issued.');
      return;
    }
    if (!(Number(good) >= 0) || good === '') {
      setMessage('Enter the good output.');
      return;
    }

    setSaving(true);
    try {
      await apiClient.post(`/production-runs/${run.id}/complete`, {
        goodOutput: Number(good),
        labourExpense: Number(labour) || 0,
        gasPowerExpense: Number(gasPower) || 0,
        electricityExpense: Number(electricity) || 0,
        otherOverheadExpense: Number(otherOverhead) || 0,
        lines,
      });
      onDone(`${run.runNo} completed. Stock updated and variances recorded.`);
    } catch (error) {
      // Stock and status are unchanged when the backend rejects the posting, so the form stays open to retry.
      const apiError = toApiError(error);
      setMessage(apiError.message);
      onError(apiError.message);
    } finally {
      setSaving(false);
    }
  };

  if (detail.loading) return <Spinner label="Loading run" />;
  if (detail.error) return <Alert tone="error">{detail.error}</Alert>;

  return (
    <form onSubmit={submit} noValidate className="space-y-5 rounded-xl border border-stone-200 bg-white p-5 shadow-sm">
      <h2 className="text-base font-semibold text-stone-900">Complete {run.runNo}</h2>
      <p className="text-sm text-stone-600">
        Enter what was actually issued from stock. Damaged units are part of the issue and are recorded as wastage.
        Completing the run posts everything at once. If any material is short, nothing is posted.
      </p>
      {message && <Alert tone="error">{message}</Alert>}

      <div className="overflow-x-auto rounded-lg border border-stone-200">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Material</Th>
              <Th align="right">Planned</Th>
              <Th align="right">Actual issued</Th>
              <Th align="right">Damaged</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {detail.data.lines.map((line) => (
              <tr key={line.id}>
                <Td>{line.itemCode} – {line.itemName} ({line.unitCode})</Td>
                <Td align="right">{formatQuantity(line.plannedQuantity)}</Td>
                <Td align="right">
                  <input type="number" min="0" step="0.001" className={`${inputClass} w-32 text-right`} value={actuals[line.id]?.issued ?? ''} onChange={(e) => setActual(line.id, 'issued', e.target.value)} />
                </Td>
                <Td align="right">
                  <input type="number" min="0" step="0.001" className={`${inputClass} w-32 text-right`} value={actuals[line.id]?.damaged ?? ''} onChange={(e) => setActual(line.id, 'damaged', e.target.value)} />
                </Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
        <Field label={`Good output (expected ${formatQuantity(detail.data.expectedOutput)})`}>
          <input type="number" min="0" step="0.001" className={inputClass} value={good} onChange={(e) => setGood(e.target.value)} />
        </Field>
        <Field label="Labour expense (₹)">
          <input type="number" min="0" step="0.01" className={inputClass} value={labour} onChange={(e) => setLabour(e.target.value)} />
        </Field>
        <Field label="Gas expense (₹)">
          <input type="number" min="0" step="0.01" className={inputClass} value={gasPower} onChange={(e) => setGasPower(e.target.value)} />
        </Field>
        <Field label="Electricity expense (₹)">
          <input type="number" min="0" step="0.01" className={inputClass} value={electricity} onChange={(e) => setElectricity(e.target.value)} />
        </Field>
        <Field label="Other overheads (₹)">
          <input type="number" min="0" step="0.01" className={inputClass} value={otherOverhead} onChange={(e) => setOtherOverhead(e.target.value)} />
        </Field>
      </div>

      <div className="flex justify-end gap-2">
        <button type="button" className={buttonSecondary} onClick={onCancel} disabled={saving}>Cancel</button>
        <button type="submit" className={buttonPrimary} disabled={saving}>{saving ? 'Posting…' : 'Post and complete run'}</button>
      </div>
    </form>
  );
}
