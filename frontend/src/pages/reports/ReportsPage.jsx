import { useEffect, useMemo, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDate, formatMoney, formatQuantity, formatPercent } from '../../utils/format';
import { buttonPrimary, buttonSecondary, cardClass, inputClass, rowsOf, Field, Td, Th } from '../inventory/common';

/**
 * Management reports, read-only. Each report is computed by the server from the stored records, and the exports
 * (CSV, Excel, PDF) are the same figures. Filters apply only where the report uses them.
 */
export default function ReportsPage() {
  const [catalogue, setCatalogue] = useState({ loading: true, rows: [], error: '' });
  const [slug, setSlug] = useState('');
  const [filters, setFilters] = useState({ from: '', to: '', customerId: '', productId: '', supplierId: '', transactionType: '' });
  const [report, setReport] = useState({ loading: false, data: null, error: '' });
  const [exporting, setExporting] = useState('');
  const [options, setOptions] = useState({ customers: [], products: [], suppliers: [] });
  const [message, setMessage] = useState('');

  useEffect(() => {
    apiClient.get('/reports')
      .then(({ data }) => {
        setCatalogue({ loading: false, rows: data, error: '' });
        setSlug((current) => current || data[0]?.id || '');
      })
      .catch((error) => setCatalogue({ loading: false, rows: [], error: toApiError(error).message }));
    Promise.all([
      apiClient.get('/customers', { params: { active: true, size: 200 } }),
      apiClient.get('/products', { params: { active: true, size: 200 } }),
      apiClient.get('/suppliers', { params: { active: true, size: 200 } }),
    ]).then(([customers, products, suppliers]) => setOptions({
      customers: rowsOf(customers.data),
      products: rowsOf(products.data),
      suppliers: rowsOf(suppliers.data),
    })).catch(() => {});
  }, []);

  const entry = useMemo(() => catalogue.rows.find((r) => r.id === slug), [catalogue.rows, slug]);
  const uses = (label) => Boolean(entry?.filters.includes(label));

  const params = () => {
    const p = {};
    if (uses('Date range') && filters.from) p.from = filters.from;
    if (uses('Date range') && filters.to) p.to = filters.to;
    if (uses('As-of date') && filters.to) p.to = filters.to;
    if (uses('Customer') && filters.customerId) p.customerId = filters.customerId;
    if (uses('Product') && filters.productId) p.productId = filters.productId;
    if (uses('Supplier') && filters.supplierId) p.supplierId = filters.supplierId;
    if (uses('Transaction type') && filters.transactionType) p.transactionType = filters.transactionType;
    return p;
  };

  const run = async () => {
    setMessage('');
    setReport({ loading: true, data: null, error: '' });
    try {
      const { data } = await apiClient.get(`/reports/${slug}`, { params: params() });
      setReport({ loading: false, data, error: '' });
    } catch (error) {
      setReport({ loading: false, data: null, error: toApiError(error).message });
    }
  };

  const exportAs = async (format) => {
    setExporting(format);
    setMessage('');
    try {
      const { data, headers } = await apiClient.get(`/reports/${slug}/export`, {
        params: { ...params(), format },
        responseType: 'blob',
      });
      const disposition = headers['content-disposition'] || '';
      const name = /filename="([^"]+)"/.exec(disposition)?.[1] || `${slug}.${format}`;
      const url = URL.createObjectURL(new Blob([data]));
      const link = document.createElement('a');
      link.href = url;
      link.download = name;
      document.body.appendChild(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) {
      setMessage(toApiError(error).message);
    } finally {
      setExporting('');
    }
  };

  return (
    <section className="space-y-6">
      <PageHeader
        title="Reports"
        description="Figures are read from the stored records when you run a report. They are not typed in or estimated. The GST summaries follow the GSTR-1 and GSTR-3B tables, but nothing is filed from here."
      />

      {catalogue.error && <Alert tone="error">{catalogue.error}</Alert>}
      {message && <Alert tone="error">{message}</Alert>}

      <div className={`${cardClass} space-y-4`}>
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="Report">
            <select className={inputClass} value={slug} disabled={catalogue.loading} onChange={(e) => { setSlug(e.target.value); setReport({ loading: false, data: null, error: '' }); }}>
              {catalogue.rows.map((r) => <option key={r.id} value={r.id}>{r.category} – {r.title}</option>)}
            </select>
          </Field>
          {entry && <p className="self-end text-sm text-stone-600">{entry.description}</p>}
        </div>

        {entry && (
          <div className="grid gap-4 md:grid-cols-3 xl:grid-cols-6">
            {uses('Date range') && (
              <>
                <Field label="From"><input type="date" className={inputClass} value={filters.from} onChange={(e) => setFilters({ ...filters, from: e.target.value })} /></Field>
                <Field label="To"><input type="date" className={inputClass} value={filters.to} onChange={(e) => setFilters({ ...filters, to: e.target.value })} /></Field>
              </>
            )}
            {uses('As-of date') && (
              <Field label="As of" hint="Leave empty for today">
                <input type="date" className={inputClass} value={filters.to} onChange={(e) => setFilters({ ...filters, to: e.target.value })} />
              </Field>
            )}
            {uses('Customer') && (
              <Field label="Customer">
                <select className={inputClass} value={filters.customerId} onChange={(e) => setFilters({ ...filters, customerId: e.target.value })}>
                  <option value="">All customers</option>
                  {options.customers.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </Field>
            )}
            {uses('Product') && (
              <Field label="Product">
                <select className={inputClass} value={filters.productId} onChange={(e) => setFilters({ ...filters, productId: e.target.value })}>
                  <option value="">All products</option>
                  {options.products.map((p) => <option key={p.id} value={p.id}>{p.sku} – {p.name}</option>)}
                </select>
              </Field>
            )}
            {uses('Supplier') && (
              <Field label="Supplier">
                <select className={inputClass} value={filters.supplierId} onChange={(e) => setFilters({ ...filters, supplierId: e.target.value })}>
                  <option value="">All suppliers</option>
                  {options.suppliers.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
                </select>
              </Field>
            )}
            {uses('Transaction type') && (
              <Field label="Transaction type" hint={transactionHint(slug)}>
                <input className={inputClass} value={filters.transactionType} onChange={(e) => setFilters({ ...filters, transactionType: e.target.value })} />
              </Field>
            )}
          </div>
        )}

        <div className="flex flex-wrap gap-2">
          <button type="button" className={buttonPrimary} disabled={!slug || report.loading} onClick={run}>
            {report.loading ? 'Running…' : 'Run report'}
          </button>
          {report.data && ['csv', 'xlsx', 'pdf'].map((format) => (
            <button key={format} type="button" className={buttonSecondary} disabled={exporting !== ''} onClick={() => exportAs(format)}>
              {exporting === format ? 'Exporting…' : `Export ${format === 'xlsx' ? 'Excel' : format.toUpperCase()}`}
            </button>
          ))}
        </div>
      </div>

      {report.loading && <Spinner label="Running report" />}
      {report.error && <Alert tone="error">{report.error}</Alert>}
      {report.data && <ReportView document={report.data} />}
    </section>
  );
}

function transactionHint(slug) {
  switch (slug) {
    case 'sales-register': return 'INVOICE or CREDIT_NOTE';
    case 'purchase-register': return 'RAW_MATERIAL or PACKAGING_MATERIAL';
    case 'stock-ledger': return 'A movement type, such as PRODUCTION_ISSUE';
    case 'planned-vs-actual-consumption': return 'RAW_MATERIAL or PACKAGING_MATERIAL';
    case 'customer-collections': return 'A payment mode, such as CASH or NEFT';
    default: return '';
  }
}

/** Formats a cell by the column kind the server sends. */
function cell(value, kind) {
  if (value === null || value === undefined || value === '') return '—';
  switch (kind) {
    case 'MONEY': return formatMoney(value);
    case 'QUANTITY': return formatQuantity(value);
    case 'INTEGER': return String(value);
    case 'PERCENT': return formatPercent(value);
    case 'DATE': return /^\d{4}-\d{2}-\d{2}$/.test(value) ? formatDate(value) : String(value);
    default: return String(value);
  }
}

function ReportView({ document }) {
  return (
    <div className="space-y-6">
      <div className={`${cardClass} text-sm text-stone-700 space-y-1`}>
        <p className="font-semibold text-stone-900">{document.title}</p>
        {Object.entries(document.filters).map(([key, value]) => <p key={key}>{key}: {value}</p>)}
        <p>Generated {new Date(document.generatedAt).toLocaleString('en-IN')}</p>
        {document.notes.map((note) => <p key={note} className="text-stone-600">{note}</p>)}
      </div>

      {document.sections.map((section) => (
        <article key={section.title} className="space-y-3">
          <div>
            <h2 className="text-base font-semibold text-stone-900">{section.title}</h2>
            {section.note && <p className="text-sm text-stone-600">{section.note}</p>}
          </div>
          <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  {section.columns.map((column) => (
                    <Th key={column.label} align={['MONEY', 'QUANTITY', 'INTEGER', 'PERCENT'].includes(column.kind) ? 'right' : 'left'}>
                      {column.label}
                    </Th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {section.rows.length === 0 && (
                  <tr><td colSpan={section.columns.length} className="px-4 py-6 text-center text-stone-500">No records for these filters.</td></tr>
                )}
                {section.rows.map((row, r) => (
                  <tr key={r} className="hover:bg-stone-50/70">
                    {row.map((value, c) => {
                      const kind = section.columns[c].kind;
                      return (
                        <Td key={c} align={['MONEY', 'QUANTITY', 'INTEGER', 'PERCENT'].includes(kind) ? 'right' : 'left'}>
                          {cell(value, kind)}
                        </Td>
                      );
                    })}
                  </tr>
                ))}
                {section.totals && (
                  <tr className="bg-stone-50 font-semibold">
                    {section.totals.map((value, c) => (
                      <Td key={c} align={['MONEY', 'QUANTITY', 'INTEGER', 'PERCENT'].includes(section.columns[c].kind) ? 'right' : 'left'}>
                        {cell(value, section.columns[c].kind)}
                      </Td>
                    ))}
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </article>
      ))}
    </div>
  );
}
