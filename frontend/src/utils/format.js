// Display formatting only. Money and quantities arrive from the backend as decimal strings or numbers, and the UI
// never calculates tax or totals itself.

const rupees = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });

/** A missing value (null, undefined or blank text) must show as a dash, not as zero. */
function toNumber(value) {
  if (value === null || value === undefined || (typeof value === 'string' && value.trim() === '')) return NaN;
  return Number(value);
}

export function formatMoney(value) {
  const number = toNumber(value);
  return Number.isFinite(number) ? rupees.format(number) : '—';
}

export function formatQuantity(value) {
  const number = toNumber(value);
  return Number.isFinite(number) ? number.toLocaleString('en-IN', { maximumFractionDigits: 3 }) : '—';
}

export function formatDate(value) {
  if (!value) return '—';
  // Date-only values are parsed as local dates, so they do not shift by a day.
  const date = new Date(value.length === 10 ? `${value}T00:00:00` : value);
  return Number.isNaN(date.getTime())
    ? String(value)
    : date.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
}

export function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? String(value)
    : date.toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' });
}

export function formatPercent(value) {
  const number = toNumber(value);
  return Number.isFinite(number) ? `${number}%` : '—';
}

export function todayIso() {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${now.getFullYear()}-${month}-${day}`;
}
