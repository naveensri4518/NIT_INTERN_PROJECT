import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import apiClient from '../../services/apiClient';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDateTime, formatQuantity } from '../../utils/format';
import {
  EmptyRow, Field, MOVEMENT_LABELS, Td, Th, inputClass, buttonSecondary, loadStockItems, useLoader,
} from './common';

const PAGE_SIZE = 50;

function quantityCell(value, unitCode) {
  const number = Number(value);
  return number === 0 ? '—' : `${formatQuantity(number)} ${unitCode}`;
}

/** Item ledger in date order. Each row shows the balance after the movement. */
export default function StockLedgerPage() {
  const [params, setParams] = useSearchParams();
  const itemType = params.get('itemType') ?? '';
  const itemId = params.get('itemId') ?? '';
  const [page, setPage] = useState(0);

  const items = useLoader(() => loadStockItems(), []);
  const selected = items.data?.find((item) => item.itemType === itemType && String(item.itemId) === itemId);

  // Going back to the first page whenever the item changes.
  useEffect(() => setPage(0), [itemType, itemId]);

  const ledger = useLoader(async () => {
    if (!itemType || !itemId) return null;
    const { data } = await apiClient.get('/inventory/ledger', {
      params: { itemType, itemId, page, size: PAGE_SIZE },
    });
    return data;
  }, [itemType, itemId, page]);

  const chooseItem = (value) => {
    if (!value) {
      setParams({});
      return;
    }
    const item = items.data.find((entry) => entry.value === value);
    setParams({ itemType: item.itemType, itemId: String(item.itemId) });
  };

  const rows = ledger.data?.content ?? [];
  const totalPages = ledger.data?.totalPages ?? 0;

  return (
    <section className="space-y-6">
      <PageHeader
        title="Stock ledger"
        description="Every movement for one item, oldest first. The balance column is the running total after each row."
      />

      {items.error && <Alert tone="error">{items.error}</Alert>}

      <div className="max-w-xl">
        <Field label="Item">
          <select
            className={inputClass}
            value={selected?.value ?? ''}
            disabled={items.loading}
            onChange={(event) => chooseItem(event.target.value)}
          >
            <option value="">{items.loading ? 'Loading items…' : 'Select an item…'}</option>
            {(items.data ?? []).map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}
          </select>
        </Field>
      </div>

      {ledger.error && <Alert tone="error">{ledger.error}</Alert>}
      {ledger.loading && itemId && <Spinner label="Loading ledger" />}

      {selected && (
        <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
          <table className="min-w-full divide-y divide-stone-200 text-sm">
            <thead className="bg-stone-50">
              <tr>
                <Th>Date</Th>
                <Th>Movement</Th>
                <Th>Reference</Th>
                <Th align="right">Qty in</Th>
                <Th align="right">Qty out</Th>
                <Th align="right">Balance</Th>
                <Th>User</Th>
                <Th>Remarks</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {rows.length === 0 && !ledger.loading && <EmptyRow colSpan={8} text="No movements for this item yet." />}
              {rows.map((row) => (
                <tr key={row.id} className="hover:bg-stone-50/70">
                  <Td>{formatDateTime(row.recordedAt)}</Td>
                  <Td>{MOVEMENT_LABELS[row.movementType] ?? row.movementType}</Td>
                  <Td>{row.sourceDocumentNo}</Td>
                  <Td align="right">{quantityCell(row.quantityIn, row.unitCode)}</Td>
                  <Td align="right">{quantityCell(row.quantityOut, row.unitCode)}</Td>
                  <Td align="right" className="font-semibold">{quantityCell(row.runningBalance, row.unitCode)}</Td>
                  <Td>{row.recordedBy}</Td>
                  <Td className="max-w-xs truncate">{row.remarks ?? '—'}</Td>
                </tr>
              ))}
            </tbody>
          </table>
          {totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-stone-200 px-4 py-3 text-sm">
              <span className="text-stone-600">Page {page + 1} of {totalPages}</span>
              <div className="flex gap-2">
                <button type="button" className={buttonSecondary} disabled={page === 0} onClick={() => setPage((p) => p - 1)}>Previous</button>
                <button type="button" className={buttonSecondary} disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)}>Next</button>
              </div>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
