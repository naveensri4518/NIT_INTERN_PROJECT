import { useCallback, useEffect, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import Alert from '../../components/ui/Alert';

// Shared pieces for the inventory screens. Every value shown comes from the backend.

export const ITEM_TYPE_LABELS = {
  RAW_MATERIAL: 'Raw material',
  PACKAGING_MATERIAL: 'Packaging material',
  FINISHED_PRODUCT: 'Finished product',
};

export const MOVEMENT_LABELS = {
  OPENING_STOCK: 'Opening stock',
  PURCHASE_RECEIPT: 'Purchase receipt',
  PRODUCTION_ISSUE: 'Production issue',
  PRODUCTION_OUTPUT: 'Production output',
  PRODUCTION_WASTAGE: 'Production wastage',
  SALES_DISPATCH: 'Sales dispatch',
  SALES_RETURN: 'Sales return',
  STOCK_ADJUSTMENT: 'Stock adjustment',
};

export const inputClass = 'w-full rounded-lg border border-stone-300 px-3 py-2 text-sm focus:border-orange-500 focus:outline-none focus:ring-2 focus:ring-orange-500/30 disabled:bg-stone-100';

export const buttonPrimary = 'rounded-lg bg-orange-600 px-4 py-2 text-sm font-semibold text-white hover:bg-orange-700 disabled:opacity-60';
export const buttonSecondary = 'rounded-lg border border-stone-300 px-3 py-1.5 text-sm font-medium text-stone-700 hover:bg-stone-50 disabled:opacity-50';

export const cardClass = 'rounded-xl border border-stone-200 bg-white p-5 shadow-sm';

/** Loads data with the loader, and exposes a reload function. Errors are shown as text, not thrown. */
export function useLoader(loader, deps) {
  const [state, setState] = useState({ loading: true, data: null, error: '' });
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let active = true;
    setState((current) => ({ ...current, loading: true, error: '' }));
    loader()
      .then((data) => {
        if (active) setState({ loading: false, data, error: '' });
      })
      .catch((error) => {
        if (active) setState({ loading: false, data: null, error: toApiError(error).message });
      });
    return () => {
      active = false;
    };
    // The caller passes the inputs that should trigger a reload.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, version]);

  const reload = useCallback(() => setVersion((v) => v + 1), []);
  return { ...state, reload };
}

/** Runs a write call and reports the result through a banner. Returns true when the call succeeded. */
export function useBanner() {
  const [banner, setBanner] = useState({ tone: 'info', text: '' });
  const clear = useCallback(() => setBanner({ tone: 'info', text: '' }), []);
  const fail = useCallback((error) => setBanner({
    tone: 'error',
    text: typeof error === 'string' ? error : toApiError(error).message,
  }), []);
  const succeed = useCallback((text) => setBanner({ tone: 'success', text }), []);
  return { banner, clear, fail, succeed, view: banner.text ? <Alert tone={banner.tone}>{banner.text}</Alert> : null };
}

/** Stock items from the balances endpoint, one entry per item across all three kinds. */
export async function loadStockItems(itemType) {
  const { data } = await apiClient.get('/inventory/balances', { params: itemType ? { itemType } : {} });
  return data.map((row) => ({
    value: `${row.itemType}:${row.itemId}`,
    itemType: row.itemType,
    itemId: row.itemId,
    code: row.code,
    name: row.name,
    unitCode: row.unitCode,
    label: `${row.code} – ${row.name} (${row.unitCode})`,
  }));
}

/** Parses a select value of the form "TYPE:id". */
export function parseItemValue(value) {
  const [itemType, id] = value.split(':');
  return { itemType, itemId: Number(id) };
}

/** Page content from a paged response. Some endpoints return a plain array. */
export function rowsOf(data) {
  return Array.isArray(data) ? data : data?.content ?? [];
}

export function Field({ label, hint, children, className = '' }) {
  return (
    <label className={`block text-sm ${className}`}>
      <span className="mb-1 block font-medium text-stone-700">{label}</span>
      {children}
      {hint && <span className="mt-1 block text-xs text-stone-500">{hint}</span>}
    </label>
  );
}

export function EmptyRow({ colSpan, text }) {
  return (
    <tr>
      <td colSpan={colSpan} className="px-4 py-8 text-center text-sm text-stone-500">{text}</td>
    </tr>
  );
}

// Full class names, so Tailwind's scanner finds them. Building class names at runtime would drop them.
const ALIGN = {
  left: 'text-left',
  right: 'text-right',
  center: 'text-center',
};

export function Th({ children, align = 'left' }) {
  return (
    <th scope="col" className={`whitespace-nowrap px-4 py-3 text-xs font-semibold uppercase tracking-wide text-stone-500 ${ALIGN[align]}`}>
      {children}
    </th>
  );
}

export function Td({ children, align = 'left', className = '' }) {
  return <td className={`whitespace-nowrap px-4 py-3 text-stone-800 ${ALIGN[align]} ${className}`}>{children}</td>;
}
