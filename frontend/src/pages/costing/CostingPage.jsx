import { useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { useAuth } from '../../context/AuthContext';
import { ROLES } from '../../config/roles';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDate, formatMoney, formatQuantity } from '../../utils/format';
import {
  EmptyRow, Field, Td, Th, buttonPrimary, buttonSecondary, cardClass, inputClass, rowsOf, useBanner, useLoader,
} from '../inventory/common';

/**
 * Product costing. Costs come from the snapshot stored on each completed run, so they do not change when purchase
 * prices change later. Per-packet figures are per good packet.
 */
export default function CostingPage() {
  const { hasAnyRole } = useAuth();
  const isAdmin = hasAnyRole([ROLES.ADMIN]);
  const [tab, setTab] = useState('runs');
  const [range, setRange] = useState({ from: '', to: '' });
  const [selectedRunId, setSelectedRunId] = useState(null);
  const banner = useBanner();

  const dateParams = { from: range.from || undefined, to: range.to || undefined };

  const runs = useLoader(
    async () => (await apiClient.get('/costing/runs', { params: { size: 100, ...dateParams } })).data,
    [range.from, range.to],
  );
  const products = useLoader(
    async () => (await apiClient.get('/costing/products', { params: dateParams })).data,
    [range.from, range.to],
  );

  const backfill = async () => {
    try {
      const { data } = await apiClient.post('/costing/backfill');
      banner.succeed(data.runsCosted === 0
        ? 'Every completed run already has a cost.'
        : `${data.runsCosted} completed run(s) costed from the ledger.`);
      runs.reload();
      products.reload();
    } catch (error) {
      banner.fail(error);
    }
  };

  return (
    <section className="space-y-6">
      <PageHeader
        title="Costing"
        description="Production cost of each run: raw materials at weighted average cost, packaging, labour, gas, electricity and other overheads. Cost per packet and estimated margin use the selling price in force when the run was costed."
        actions={isAdmin ? <button type="button" className={buttonSecondary} onClick={backfill}>Cost older runs</button> : null}
      />

      {banner.view}

      <div className="flex flex-wrap items-end gap-3">
        <Field label="From">
          <input type="date" className={inputClass} value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} />
        </Field>
        <Field label="To">
          <input type="date" className={inputClass} value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} />
        </Field>
        <div className="flex gap-2">
          <button type="button" className={tab === 'runs' ? buttonPrimary : buttonSecondary} onClick={() => setTab('runs')}>Run costs</button>
          <button type="button" className={tab === 'products' ? buttonPrimary : buttonSecondary} onClick={() => setTab('products')}>Product profitability</button>
        </div>
      </div>

      {tab === 'runs' && (
        <>
          {runs.error && <Alert tone="error">{runs.error}</Alert>}
          {runs.loading && <Spinner label="Loading run costs" />}
          <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Run</Th>
                  <Th>Product</Th>
                  <Th>Date</Th>
                  <Th align="right">Good packets</Th>
                  <Th align="right">Materials</Th>
                  <Th align="right">Packaging</Th>
                  <Th align="right">Overheads</Th>
                  <Th align="right">Total cost</Th>
                  <Th align="right">Cost per packet</Th>
                  <Th align="right">Price</Th>
                  <Th align="right">Margin</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {rowsOf(runs.data).length === 0 && !runs.loading && <EmptyRow colSpan={11} text="No completed runs in this period." />}
                {rowsOf(runs.data).map((row) => (
                  <tr key={row.runId} className={`hover:bg-stone-50/70 ${selectedRunId === row.runId ? 'bg-orange-50/60' : ''}`}>
                    <Td>
                      <button type="button" className="font-medium text-orange-800 hover:underline" onClick={() => setSelectedRunId(row.runId)}>
                        {row.runNo}
                      </button>
                    </Td>
                    <Td>{row.productSku} – {row.productName}</Td>
                    <Td>{formatDate(row.runDate)}</Td>
                    <Td align="right">{formatQuantity(row.goodPackets)}</Td>
                    <Td align="right">{row.costed ? formatMoney(row.rawMaterialCost) : '—'}</Td>
                    <Td align="right">{row.costed ? formatMoney(row.packagingCost) : '—'}</Td>
                    <Td align="right">{row.costed ? formatMoney(row.overheadCost) : '—'}</Td>
                    <Td align="right">{row.costed ? formatMoney(row.totalRunCost) : '—'}</Td>
                    <Td align="right">{row.costed && row.costPerPacket != null ? formatMoney(row.costPerPacket) : '—'}</Td>
                    <Td align="right">{row.sellingPrice != null ? formatMoney(row.sellingPrice) : '—'}</Td>
                    <Td align="right">
                      {row.grossMarginPercent != null ? `${row.grossMarginPercent}%` : '—'}
                    </Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {selectedRunId && (
            <RunCostDetail key={selectedRunId} runId={selectedRunId} onClose={() => setSelectedRunId(null)} />
          )}
        </>
      )}

      {tab === 'products' && (
        <>
          {products.error && <Alert tone="error">{products.error}</Alert>}
          {products.loading && <Spinner label="Loading product profitability" />}
          <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Product</Th>
                  <Th align="right">Costed runs</Th>
                  <Th align="right">Good packets</Th>
                  <Th align="right">Total cost</Th>
                  <Th align="right">Cost per packet</Th>
                  <Th align="right">Current price</Th>
                  <Th align="right">Revenue</Th>
                  <Th align="right">Estimated margin</Th>
                  <Th align="right">Margin</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {(products.data ?? []).length === 0 && !products.loading && <EmptyRow colSpan={9} text="No costed runs in this period." />}
                {(products.data ?? []).map((row) => (
                  <tr key={row.productId} className="hover:bg-stone-50/70">
                    <Td>{row.productSku} – {row.productName}</Td>
                    <Td align="right">{row.costedRuns}</Td>
                    <Td align="right">{formatQuantity(row.goodPackets)}</Td>
                    <Td align="right">{formatMoney(row.totalRunCost)}</Td>
                    <Td align="right">{row.costPerPacket != null ? formatMoney(row.costPerPacket) : '—'}</Td>
                    <Td align="right">{formatMoney(row.currentSellingPrice)}</Td>
                    <Td align="right">{formatMoney(row.revenue)}</Td>
                    <Td align="right">{formatMoney(row.estimatedGrossMargin)}</Td>
                    <Td align="right">{row.grossMarginPercent != null ? `${row.grossMarginPercent}%` : '—'}</Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="text-sm text-stone-600">
            Revenue and margin use the selling price stored on each run. The current price column shows the price
            today, for comparison.
          </p>
        </>
      )}
    </section>
  );
}

/** Cost breakdown of one run: every overhead, and the weighted average rate and cost of each material. */
function RunCostDetail({ runId, onClose }) {
  const detail = useLoader(async () => (await apiClient.get(`/costing/runs/${runId}`)).data, [runId]);
  const data = detail.data;

  return (
    <article className={`${cardClass} space-y-5`}>
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-stone-900">
            {data ? `${data.summary.runNo} – ${data.summary.productName}` : 'Run cost'}
          </h2>
          {data && (
            <p className="mt-1 text-sm text-stone-600">
              Run date {formatDate(data.summary.runDate)} · {formatQuantity(data.summary.goodPackets)} good packets
              {data.summary.costingMethod && ` · Costing method ${data.summary.costingMethod.replace(/_/g, ' ').toLowerCase()}`}
            </p>
          )}
        </div>
        <button type="button" className={buttonSecondary} onClick={onClose}>Close</button>
      </div>

      {detail.loading && <Spinner label="Loading run cost" />}
      {detail.error && <Alert tone="error">{detail.error}</Alert>}

      {data && !data.summary.costed && (
        <Alert tone="info">
          This run was completed before costing was introduced. Use “Cost older runs” to calculate its cost from the ledger.
        </Alert>
      )}

      {data && data.summary.costed && (
        <>
          <div className="grid gap-6 lg:grid-cols-2">
            <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm">
              <dt className="text-stone-600">Raw materials</dt><dd className="text-right">{formatMoney(data.summary.rawMaterialCost)}</dd>
              <dt className="text-stone-600">Packaging</dt><dd className="text-right">{formatMoney(data.summary.packagingCost)}</dd>
              <dt className="text-stone-600">Labour</dt><dd className="text-right">{formatMoney(data.labourCost)}</dd>
              <dt className="text-stone-600">Gas</dt><dd className="text-right">{formatMoney(data.gasCost)}</dd>
              <dt className="text-stone-600">Electricity</dt><dd className="text-right">{formatMoney(data.electricityCost)}</dd>
              <dt className="text-stone-600">Other overheads</dt><dd className="text-right">{formatMoney(data.otherOverheadCost)}</dd>
              <dt className="font-semibold text-stone-900">Total run cost</dt><dd className="text-right font-semibold">{formatMoney(data.summary.totalRunCost)}</dd>
            </dl>
            <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm">
              <dt className="text-stone-600">Cost per packet</dt><dd className="text-right font-semibold">{formatMoney(data.summary.costPerPacket)}</dd>
              <dt className="text-stone-600">Selling price (at costing)</dt><dd className="text-right">{formatMoney(data.summary.sellingPrice)}</dd>
              <dt className="text-stone-600">Estimated margin per packet</dt><dd className="text-right">{formatMoney(data.summary.grossMarginPerPacket)}</dd>
              <dt className="text-stone-600">Estimated gross margin</dt><dd className="text-right">{data.summary.grossMarginPercent != null ? `${data.summary.grossMarginPercent}%` : '—'}</dd>
            </dl>
          </div>

          <div className="overflow-x-auto rounded-lg border border-stone-200">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Material</Th>
                  <Th align="right">Issued</Th>
                  <Th align="right">Damaged</Th>
                  <Th align="right">Weighted average rate</Th>
                  <Th align="right">Material cost</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {data.materials.map((line) => (
                  <tr key={line.lineId}>
                    <Td>{line.itemCode} – {line.itemName}</Td>
                    <Td align="right">{formatQuantity(line.issuedQuantity)} {line.unitCode}</Td>
                    <Td align="right">{formatQuantity(line.damagedQuantity)}</Td>
                    <Td align="right">{formatMoney(line.unitCost)} / {line.unitCode}</Td>
                    <Td align="right">{formatMoney(line.materialCost)}</Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="text-sm text-stone-600">
            Damaged units are costed too, because they were taken from stock for this run.
          </p>
        </>
      )}
    </article>
  );
}
