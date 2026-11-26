import { useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient from '../../services/apiClient';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatQuantity } from '../../utils/format';
import { EmptyRow, ITEM_TYPE_LABELS, Td, Th, cardClass, rowsOf, useLoader } from './common';

const FILTERS = [
  { value: '', label: 'All items' },
  { value: 'RAW_MATERIAL', label: 'Raw materials' },
  { value: 'PACKAGING_MATERIAL', label: 'Packaging' },
  { value: 'FINISHED_PRODUCT', label: 'Finished goods' },
];

function Card({ label, value, tone = 'default' }) {
  const color = tone === 'alert' ? 'text-rose-700' : 'text-stone-900';
  return (
    <div className={cardClass}>
      <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">{label}</p>
      <p className={`mt-2 text-2xl font-semibold ${color}`}>{value}</p>
    </div>
  );
}

/** Balances for every item, with low-stock flags. Balances are read from the ledger, never typed in. */
export default function StockSummaryPage() {
  const [filter, setFilter] = useState('');
  const summary = useLoader(async () => (await apiClient.get('/inventory/summary')).data, []);
  const balances = useLoader(async () => (await apiClient.get('/inventory/balances')).data, []);

  const loading = summary.loading || balances.loading;
  const error = summary.error || balances.error;
  const rows = rowsOf(balances.data).filter((row) => !filter || row.itemType === filter);

  return (
    <section className="space-y-6">
      <PageHeader
        title="Stock summary"
        description="Balances are the sum of the stock ledger. Items at or below their reorder level are flagged."
      />

      {error && <Alert tone="error">{error}</Alert>}
      {loading && !summary.data && <Spinner label="Loading stock" />}

      {summary.data && (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <Card label="Raw materials" value={summary.data.rawMaterialCount} />
          <Card label="Packaging materials" value={summary.data.packagingMaterialCount} />
          <Card label="Finished goods" value={summary.data.finishedProductCount} />
          <Card label="Low-stock items" value={summary.data.lowStockCount} tone={summary.data.lowStockCount ? 'alert' : 'default'} />
        </div>
      )}

      {summary.data?.lowStockCount > 0 && (
        <Alert tone="error">
          Low stock: {summary.data.lowStockItems.map((item) => `${item.code} (${formatQuantity(item.balanceQuantity)} ${item.unitCode})`).join(', ')}
        </Alert>
      )}

      <div className="flex flex-wrap gap-2">
        {FILTERS.map((option) => (
          <button
            key={option.value || 'all'}
            type="button"
            onClick={() => setFilter(option.value)}
            className={`rounded-full px-3 py-1 text-sm font-medium ring-1 ring-inset ${
              filter === option.value ? 'bg-orange-600 text-white ring-orange-600' : 'bg-white text-stone-700 ring-stone-300 hover:bg-stone-50'
            }`}
          >
            {option.label}
          </button>
        ))}
      </div>

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Item</Th>
              <Th>Kind</Th>
              <Th align="right">Balance</Th>
              <Th align="right">Reorder level</Th>
              <Th>Status</Th>
              <Th>Ledger</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {rows.length === 0 && !loading && <EmptyRow colSpan={6} text="No items to show." />}
            {rows.map((row) => (
              <tr key={`${row.itemType}-${row.itemId}`} className="hover:bg-stone-50/70">
                <Td>{row.code} – {row.name}</Td>
                <Td>{ITEM_TYPE_LABELS[row.itemType]}</Td>
                <Td align="right">{formatQuantity(row.balanceQuantity)} {row.unitCode}</Td>
                <Td align="right">{row.reorderLevel == null ? '—' : `${formatQuantity(row.reorderLevel)} ${row.unitCode}`}</Td>
                <Td>
                  {row.lowStock
                    ? <span className="rounded-full bg-rose-50 px-2.5 py-0.5 text-xs font-medium text-rose-800 ring-1 ring-inset ring-rose-200">Low stock</span>
                    : <span className="text-stone-500">OK</span>}
                </Td>
                <Td>
                  <Link
                    to={`/inventory/ledger?itemType=${row.itemType}&itemId=${row.itemId}`}
                    className="font-medium text-orange-700 hover:underline"
                  >
                    View ledger
                  </Link>
                </Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
