import { useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDateTime } from '../../utils/format';
import { buttonSecondary, cardClass, Field, inputClass, Td, Th, EmptyRow } from '../inventory/common';

const PAGE_SIZE = 50;

const ENTITY_TYPES = ['', 'INVOICE', 'CREDIT_NOTE', 'PAYMENT', 'PRODUCTION_RUN', 'SALES_ORDER', 'DISPATCH', 'PURCHASE',
  'CUSTOMER', 'RAW_MATERIAL', 'PACKAGING_MATERIAL', 'BILL_OF_MATERIAL', 'STOCK_MOVEMENT', 'USER'];

/**
 * Audit trail, read-only. Each entry shows who did what and, for invoices, payments and production runs, the values
 * before and after the change. Entries cannot be edited or deleted, here or in the database.
 */
export default function AuditTrailPage() {
  const [filters, setFilters] = useState({ entityType: '', entityId: '', action: '', username: '', from: '', to: '' });
  const [applied, setApplied] = useState(filters);
  const [page, setPage] = useState(0);
  const [list, setList] = useState({ loading: true, rows: [], total: 0, error: '' });
  const [open, setOpen] = useState(null);

  useEffect(() => {
    let active = true;
    setList((current) => ({ ...current, loading: true, error: '' }));
    const params = { page, size: PAGE_SIZE };
    Object.entries(applied).forEach(([key, value]) => { if (value) params[key] = value; });
    apiClient.get('/audit-logs', { params })
      .then(({ data }) => active && setList({ loading: false, rows: data.content, total: data.totalElements, error: '' }))
      .catch((error) => active && setList({ loading: false, rows: [], total: 0, error: toApiError(error).message }));
    return () => {
      active = false;
    };
  }, [applied, page]);

  const search = (event) => {
    event.preventDefault();
    setPage(0);
    setApplied(filters);
  };

  const totalPages = Math.max(1, Math.ceil(list.total / PAGE_SIZE));

  return (
    <section className="space-y-6">
      <PageHeader
        title="Audit trail"
        description="Every business action, with the user, the record and the time. Changes to invoices, payments, credit notes and production runs also show the values before and after. Entries are never edited or deleted."
      />

      <form onSubmit={search} className={`${cardClass} grid gap-4 md:grid-cols-3 xl:grid-cols-6`}>
        <Field label="Record type">
          <select className={inputClass} value={filters.entityType} onChange={(e) => setFilters({ ...filters, entityType: e.target.value })}>
            {ENTITY_TYPES.map((type) => <option key={type} value={type}>{type || 'All types'}</option>)}
          </select>
        </Field>
        <Field label="Record ID">
          <input className={inputClass} value={filters.entityId} onChange={(e) => setFilters({ ...filters, entityId: e.target.value })} />
        </Field>
        <Field label="Action">
          <input className={inputClass} placeholder="INVOICE_CANCELLED" value={filters.action} onChange={(e) => setFilters({ ...filters, action: e.target.value })} />
        </Field>
        <Field label="User">
          <input className={inputClass} value={filters.username} onChange={(e) => setFilters({ ...filters, username: e.target.value })} />
        </Field>
        <Field label="From"><input type="date" className={inputClass} value={filters.from} onChange={(e) => setFilters({ ...filters, from: e.target.value })} /></Field>
        <Field label="To"><input type="date" className={inputClass} value={filters.to} onChange={(e) => setFilters({ ...filters, to: e.target.value })} /></Field>
        <div className="md:col-span-3 xl:col-span-6">
          <button type="submit" className={buttonSecondary}>Apply filters</button>
        </div>
      </form>

      {list.error && <Alert tone="error">{list.error}</Alert>}
      {list.loading && <Spinner label="Loading audit trail" />}

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>When</Th>
              <Th>User</Th>
              <Th>Action</Th>
              <Th>Record</Th>
              <Th>Details</Th>
              <Th>Values</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {!list.loading && list.rows.length === 0 && <EmptyRow colSpan={6} text="No entries match these filters." />}
            {list.rows.map((row) => (
              <tr key={row.id} className="align-top hover:bg-stone-50/70">
                <Td>{formatDateTime(row.occurredAt)}</Td>
                <Td>{row.username ?? '—'}</Td>
                <Td>{row.action}</Td>
                <Td>{row.entityType} #{row.entityId ?? '—'}</Td>
                <Td className="whitespace-normal">{row.details ?? '—'}</Td>
                <Td>
                  {row.beforeValues || row.afterValues ? (
                    <button type="button" className="text-orange-800 hover:underline" onClick={() => setOpen(open === row.id ? null : row.id)}>
                      {open === row.id ? 'Hide' : 'Show'} before and after
                    </button>
                  ) : '—'}
                  {open === row.id && (
                    <div className="mt-2 grid gap-3 md:grid-cols-2">
                      <ValueBlock title="Before" values={row.beforeValues} />
                      <ValueBlock title="After" values={row.afterValues} />
                    </div>
                  )}
                </Td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="flex items-center justify-between text-sm text-stone-600">
        <span>{list.total} entries</span>
        <div className="flex gap-2">
          <button type="button" className={buttonSecondary} disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</button>
          <span className="self-center">Page {page + 1} of {totalPages}</span>
          <button type="button" className={buttonSecondary} disabled={page + 1 >= totalPages} onClick={() => setPage(page + 1)}>Older</button>
        </div>
      </div>
    </section>
  );
}

function ValueBlock({ title, values }) {
  return (
    <div>
      <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">{title}</p>
      {values ? (
        <dl className="mt-1 grid grid-cols-2 gap-x-3 gap-y-1 rounded-lg bg-stone-50 p-3 text-xs">
          {Object.entries(values).map(([key, value]) => (
            <div key={key} className="contents">
              <dt className="text-stone-600">{key}</dt>
              <dd className="break-all text-stone-900">{typeof value === 'object' ? JSON.stringify(value) : String(value ?? '—')}</dd>
            </div>
          ))}
        </dl>
      ) : (
        <p className="mt-1 text-xs text-stone-500">None. This entry created the record.</p>
      )}
    </div>
  );
}
