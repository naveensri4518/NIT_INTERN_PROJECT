import { useEffect, useMemo, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { OPTION_SOURCES } from '../../services/optionSources';
import { useAuth } from '../../context/AuthContext';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import ConfirmDialog from '../../components/ui/ConfirmDialog';
import MasterFormDialog from './MasterFormDialog';
import { formatDate, formatMoney, formatPercent, formatQuantity } from '../../utils/format';

const PAGE_SIZE = 20;

function renderCell(column, row) {
  const value = row[column.key];
  switch (column.type) {
    case 'money': return formatMoney(value);
    case 'quantity': return formatQuantity(value);
    case 'percent': return formatPercent(value);
    case 'date': return formatDate(value);
    case 'active': return <StatusBadge status={value ? 'ACTIVE' : 'INACTIVE'} />;
    case 'status': return <StatusBadge status={value} />;
    case 'count': return Array.isArray(value) ? value.length : value ?? 0;
    default: return value == null || value === '' ? '—' : String(value);
  }
}

/** A filter dropdown. Options come from the named source, or from the static list in the module definition. */
function FilterSelect({ filter, value, onChange }) {
  const [sourceOptions, setSourceOptions] = useState([]);

  useEffect(() => {
    if (!filter.optionsFrom) return undefined;
    let active = true;
    OPTION_SOURCES[filter.optionsFrom]()
      .then((list) => {
        if (active) setSourceOptions([{ value: '', label: `All ${filter.label.toLowerCase()}` }, ...list]);
      })
      .catch(() => {
        if (active) setSourceOptions([]);
      });
    return () => {
      active = false;
    };
  }, [filter]);

  const options = filter.options ?? sourceOptions;
  return (
    <select
      aria-label={filter.label}
      value={value}
      onChange={(event) => onChange(filter.key, event.target.value)}
      className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-sm focus:border-orange-500 focus:outline-none"
    >
      {options.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
    </select>
  );
}

/**
 * List, search, filter and maintain one master data module. The module definition (module.fields, module.columns,
 * module.roles) decides what is shown. Actions are shown only to the roles allowed to perform them.
 */
export default function MasterCrudPage({ module }) {
  const { hasAnyRole } = useAuth();
  const canWrite = hasAnyRole(module.roles.write);
  const canToggle = hasAnyRole(module.roles.toggle);
  const canRemove = hasAnyRole(module.roles.remove);

  const emptyFilters = useMemo(
    () => Object.fromEntries((module.filters ?? []).map((f) => [f.key, ''])),
    [module],
  );

  const [searchText, setSearchText] = useState('');
  const [query, setQuery] = useState({ q: '', page: 0, filters: emptyFilters });
  const [list, setList] = useState({ loading: true, rows: [], totalElements: 0, totalPages: 0, error: '', forbidden: false });
  const [reloadToken, setReloadToken] = useState(0);
  const [banner, setBanner] = useState({ tone: 'info', text: '' });
  const [editor, setEditor] = useState(null);
  const [confirm, setConfirm] = useState(null);
  const [busy, setBusy] = useState(false);
  const [confirmError, setConfirmError] = useState('');

  // Search waits until typing pauses, so each keystroke does not send a request.
  useEffect(() => {
    const timer = setTimeout(() => {
      const term = searchText.trim();
      setQuery((current) => (current.q === term ? current : { ...current, q: term, page: 0 }));
    }, 300);
    return () => clearTimeout(timer);
  }, [searchText]);

  const params = useMemo(() => {
    const result = { page: query.page, size: PAGE_SIZE };
    if (query.q) result.q = query.q;
    for (const [key, value] of Object.entries(query.filters)) {
      if (value !== '') result[key] = value;
    }
    return result;
  }, [query]);

  useEffect(() => {
    let active = true;
    setList((current) => ({ ...current, loading: true, error: '', forbidden: false }));
    apiClient.get(module.endpoint, { params })
      .then(({ data }) => {
        if (!active) return;
        setList({
          loading: false,
          rows: data.content ?? [],
          totalElements: data.totalElements ?? 0,
          totalPages: data.totalPages ?? 0,
          error: '',
          forbidden: false,
        });
      })
      .catch((error) => {
        if (!active) return;
        const apiError = toApiError(error);
        setList({
          loading: false,
          rows: [],
          totalElements: 0,
          totalPages: 0,
          error: apiError.status === 403 ? '' : apiError.message,
          forbidden: apiError.status === 403,
        });
      });
    return () => {
      active = false;
    };
  }, [module.endpoint, params, reloadToken]);

  const setFilter = (key, value) => setQuery((current) => ({
    ...current,
    page: 0,
    filters: { ...current.filters, [key]: value },
  }));

  const clearFilters = () => {
    setSearchText('');
    setQuery({ q: '', page: 0, filters: emptyFilters });
  };

  const filtersActive = Boolean(query.q) || Object.values(query.filters).some(Boolean);

  // Row actions. A BOM can be edited only while it is a draft, and deleted only while it is not active.
  const rowActions = (row) => {
    const actions = [];
    const editable = module.lifecycle === 'bom' ? row.status === 'DRAFT' : true;
    if (canWrite && editable) actions.push({ kind: 'edit', label: 'Edit' });
    if (canToggle) {
      const target = module.lifecycle === 'bom'
        ? (row.status === 'ACTIVE' ? 'deactivate' : 'activate')
        : (row.active ? 'deactivate' : 'activate');
      actions.push({ kind: 'toggle', label: target === 'activate' ? 'Activate' : 'Deactivate', target, tone: target === 'deactivate' ? 'danger' : 'primary' });
    }
    const deletable = module.lifecycle === 'bom' ? row.status !== 'ACTIVE' : true;
    if (canRemove && deletable) actions.push({ kind: 'delete', label: 'Delete', tone: 'danger' });
    return actions;
  };

  const showActionColumn = list.rows.some((row) => rowActions(row).length > 0);

  const runConfirmed = async () => {
    setBusy(true);
    setConfirmError('');
    try {
      if (confirm.kind === 'delete') {
        await apiClient.delete(`${module.endpoint}/${confirm.row.id}`);
        setBanner({ tone: 'success', text: `${capitalise(module.noun)} deleted.` });
      } else {
        await apiClient.post(`${module.endpoint}/${confirm.row.id}/${confirm.target}`);
        setBanner({ tone: 'success', text: `${capitalise(module.noun)} ${confirm.target === 'activate' ? 'activated' : 'deactivated'}.` });
      }
      setConfirm(null);
      setReloadToken((token) => token + 1);
    } catch (error) {
      setConfirmError(toApiError(error).message);
    } finally {
      setBusy(false);
    }
  };

  const confirmText = () => {
    if (!confirm) return '';
    const name = confirm.row.name ?? confirm.row.sku ?? confirm.row.code ?? confirm.row.productSku;
    if (confirm.kind === 'delete') {
      return `Delete ${module.noun} "${name}"? A record that has been used in transactions cannot be deleted. In that case the server will say so and you should deactivate it instead.`;
    }
    return confirm.target === 'deactivate'
      ? `Deactivate ${module.noun} "${name}"? It stays in history but cannot be used in new transactions.`
      : `Activate ${module.noun} "${name}"?`;
  };

  return (
    <section className="space-y-6">
      <PageHeader
        title={module.title}
        description={module.description}
        actions={canWrite && (
          <button type="button" onClick={() => setEditor({ record: null })} className="rounded-lg bg-orange-600 px-4 py-2 text-sm font-semibold text-white hover:bg-orange-700">
            New {module.noun}
          </button>
        )}
      />

      <Alert tone={banner.tone}>{banner.text}</Alert>
      {list.forbidden && <Alert tone="error">Your role does not include access to this list.</Alert>}
      {list.error && <Alert tone="error">{list.error}</Alert>}

      <div className="flex flex-col gap-3 lg:flex-row lg:items-center">
        <input
          type="search"
          aria-label={`Search ${module.title.toLowerCase()}`}
          placeholder="Search…"
          value={searchText}
          onChange={(event) => setSearchText(event.target.value)}
          className="w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-sm focus:border-orange-500 focus:outline-none lg:max-w-xs"
        />
        <div className="flex flex-wrap items-center gap-2">
          {(module.filters ?? []).map((filter) => (
            <FilterSelect key={filter.key} filter={filter} value={query.filters[filter.key] ?? ''} onChange={setFilter} />
          ))}
          {filtersActive && (
            <button type="button" onClick={clearFilters} className="text-sm font-medium text-orange-700 hover:underline">
              Clear
            </button>
          )}
        </div>
      </div>

      {list.loading && list.rows.length === 0 && <Spinner label="Loading records" />}

      {!list.loading && !list.error && !list.forbidden && list.rows.length === 0 && (
        <p className="rounded-lg border border-dashed border-stone-300 bg-white px-4 py-10 text-center text-sm text-stone-500">
          {filtersActive ? 'No records match these filters.' : `No ${module.title.toLowerCase()} yet.`}
        </p>
      )}

      {list.rows.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
          <table className="min-w-full divide-y divide-stone-200 text-sm">
            <thead className="bg-stone-50">
              <tr>
                {module.columns.map((column) => (
                  <th key={column.key} scope="col" className="whitespace-nowrap px-4 py-3 text-left text-xs font-semibold uppercase tracking-wide text-stone-500">
                    {column.label}
                  </th>
                ))}
                {showActionColumn && <th scope="col" className="px-4 py-3 text-right text-xs font-semibold uppercase tracking-wide text-stone-500">Actions</th>}
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {list.rows.map((row) => (
                <tr key={row.id} className="hover:bg-stone-50/70">
                  {module.columns.map((column) => (
                    <td key={column.key} className="whitespace-nowrap px-4 py-3 text-stone-800">{renderCell(column, row)}</td>
                  ))}
                  {showActionColumn && (
                    <td className="whitespace-nowrap px-4 py-3 text-right">
                      <div className="flex justify-end gap-2">
                        {rowActions(row).map((action) => (
                          <button
                            key={action.label}
                            type="button"
                            onClick={() => {
                              setConfirmError('');
                              if (action.kind === 'edit') setEditor({ record: row });
                              else setConfirm({ kind: action.kind, target: action.target, row });
                            }}
                            className={`rounded-md border px-3 py-1 text-xs font-medium ${
                              action.tone === 'danger'
                                ? 'border-rose-300 text-rose-700 hover:bg-rose-50'
                                : 'border-orange-300 text-orange-800 hover:bg-orange-50'
                            }`}
                          >
                            {action.label}
                          </button>
                        ))}
                      </div>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {list.totalElements > 0 && (
        <div className="flex flex-col gap-3 text-sm text-stone-600 sm:flex-row sm:items-center sm:justify-between">
          <span>{list.totalElements} record{list.totalElements === 1 ? '' : 's'}</span>
          <div className="flex items-center gap-2">
            <button type="button" disabled={query.page <= 0 || list.loading} onClick={() => setQuery((q) => ({ ...q, page: q.page - 1 }))} className="rounded-md border border-stone-300 px-3 py-1 hover:bg-stone-50 disabled:opacity-40">
              Previous
            </button>
            <span>Page {query.page + 1} of {Math.max(list.totalPages, 1)}</span>
            <button type="button" disabled={query.page + 1 >= list.totalPages || list.loading} onClick={() => setQuery((q) => ({ ...q, page: q.page + 1 }))} className="rounded-md border border-stone-300 px-3 py-1 hover:bg-stone-50 disabled:opacity-40">
              Next
            </button>
          </div>
        </div>
      )}

      {editor && (
        <MasterFormDialog
          module={module}
          record={editor.record}
          onClose={() => setEditor(null)}
          onSaved={(text) => {
            setEditor(null);
            setBanner({ tone: 'success', text });
            setReloadToken((token) => token + 1);
          }}
        />
      )}

      <ConfirmDialog
        open={Boolean(confirm)}
        title={confirm?.kind === 'delete' ? `Delete ${module.noun}` : confirm?.target === 'deactivate' ? `Deactivate ${module.noun}` : `Activate ${module.noun}`}
        message={confirmText()}
        confirmLabel={confirm?.kind === 'delete' ? 'Delete' : confirm?.target === 'deactivate' ? 'Deactivate' : 'Activate'}
        tone={confirm?.kind === 'delete' || confirm?.target === 'deactivate' ? 'danger' : 'primary'}
        busy={busy}
        error={confirmError}
        onConfirm={runConfirmed}
        onCancel={() => setConfirm(null)}
      />
    </section>
  );
}

function capitalise(text) {
  return text.charAt(0).toUpperCase() + text.slice(1);
}
