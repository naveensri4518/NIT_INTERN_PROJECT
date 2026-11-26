import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatMoney, formatQuantity, todayIso } from '../../utils/format';

/**
 * Order entry for salesmen, built for a phone: choose the customer, search products and enter quantities, check the
 * prices and stock, then submit. Prices and GST come from the server. The totals on this screen are estimates until the
 * server recalculates them on submit.
 */
const STEPS = ['Customer', 'Products', 'Review'];

export default function CreateOrderPage() {
  const [step, setStep] = useState(0);
  const [customer, setCustomer] = useState(null);
  const [orderDate, setOrderDate] = useState(todayIso());
  const [notes, setNotes] = useState('');
  const [cart, setCart] = useState({});
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [created, setCreated] = useState(null);

  const lines = Object.values(cart).filter((line) => Number(line.quantity) > 0);
  const estimate = useMemo(() => lines.reduce((sum, line) => {
    const taxable = Number(line.quantity) * Number(line.unitPrice);
    return sum + taxable + taxable * (Number(line.gstRate) / 100);
  }, 0), [lines]);

  const reset = () => {
    setStep(0);
    setCustomer(null);
    setNotes('');
    setCart({});
    setCreated(null);
    setError('');
  };

  const submit = async () => {
    setSubmitting(true);
    setError('');
    try {
      const { data } = await apiClient.post('/sales-orders', {
        customerId: customer.id,
        orderDate,
        notes: notes.trim() || null,
        items: lines.map((line) => ({ productId: line.productId, quantity: Number(line.quantity) })),
      });
      setCreated(data);
    } catch (err) {
      setError(toApiError(err).message);
    } finally {
      setSubmitting(false);
    }
  };

  if (created) {
    return (
      <section className="mx-auto max-w-lg space-y-4 pb-24">
        <Alert tone="success">
          Order {created.orderNo} submitted for {formatMoney(created.grandTotal)} including GST. It waits for approval.
        </Alert>
        <div className="flex flex-col gap-3">
          <button type="button" onClick={reset} className="rounded-lg bg-orange-600 px-4 py-3 text-base font-semibold text-white">New order</button>
          <Link to="/sales/my-orders" className="rounded-lg border border-stone-300 px-4 py-3 text-center text-base font-medium">View my orders</Link>
        </div>
      </section>
    );
  }

  return (
    <section className="mx-auto max-w-2xl space-y-5 pb-28">
      <header>
        <h1 className="text-xl font-semibold text-stone-900">New order</h1>
        <ol className="mt-3 flex gap-2 text-sm">
          {STEPS.map((label, index) => (
            <li key={label} className={`flex-1 rounded-full px-3 py-1.5 text-center ring-1 ring-inset ${
              index === step ? 'bg-orange-600 text-white ring-orange-600' : index < step ? 'bg-orange-50 text-orange-800 ring-orange-200' : 'bg-white text-stone-500 ring-stone-300'
            }`}>
              {index + 1}. {label}
            </li>
          ))}
        </ol>
      </header>

      {error && <Alert tone="error">{error}</Alert>}

      {step === 0 && (
        <CustomerStep
          selected={customer}
          onSelect={(chosen) => {
            setCustomer(chosen);
            setCart({});
            setStep(1);
          }}
        />
      )}

      {step === 1 && customer && (
        <ProductStep
          customer={customer}
          cart={cart}
          setCart={setCart}
          onBack={() => setStep(0)}
        />
      )}

      {step === 2 && customer && (
        <ReviewStep
          customer={customer}
          lines={lines}
          orderDate={orderDate}
          setOrderDate={setOrderDate}
          notes={notes}
          setNotes={setNotes}
          estimate={estimate}
          onBack={() => setStep(1)}
          onSubmit={submit}
          submitting={submitting}
        />
      )}

      {step === 1 && (
        <StickyBar
          count={lines.length}
          estimate={estimate}
          action={lines.length ? 'Review' : null}
          onAction={() => setStep(2)}
        />
      )}
    </section>
  );
}

function CustomerStep({ selected, onSelect }) {
  const [query, setQuery] = useState('');
  const [state, setState] = useState({ loading: true, rows: [], error: '' });

  useEffect(() => {
    let active = true;
    const timer = setTimeout(() => {
      setState((current) => ({ ...current, loading: true }));
      apiClient.get('/customers', { params: { q: query, active: true, size: 30 } })
        .then(({ data }) => active && setState({ loading: false, rows: data.content ?? [], error: '' }))
        .catch((err) => active && setState({ loading: false, rows: [], error: toApiError(err).message }));
    }, 250);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [query]);

  return (
    <div className="space-y-3">
      <label className="block">
        <span className="sr-only">Search customers</span>
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search customer name or city"
          className="w-full rounded-xl border border-stone-300 px-4 py-3 text-base focus:border-orange-500 focus:outline-none focus:ring-2 focus:ring-orange-500/30"
        />
      </label>
      {state.error && <Alert tone="error">{state.error}</Alert>}
      {state.loading && <Spinner label="Finding customers" />}
      {!state.loading && state.rows.length === 0 && <p className="text-sm text-stone-500">No active customers match.</p>}
      <ul className="space-y-2">
        {state.rows.map((customer) => (
          <li key={customer.id}>
            <button
              type="button"
              onClick={() => onSelect(customer)}
              className={`w-full rounded-xl border px-4 py-3 text-left ${selected?.id === customer.id ? 'border-orange-500 bg-orange-50' : 'border-stone-200 bg-white hover:bg-stone-50'}`}
            >
              <span className="block text-base font-semibold text-stone-900">{customer.name}</span>
              <span className="block text-sm text-stone-600">
                {customer.customerType === 'DISTRIBUTOR' ? 'Distributor' : 'Retailer'} · {customer.city ?? '—'} · {customer.stateName}
              </span>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}

function ProductStep({ customer, cart, setCart, onBack }) {
  const [query, setQuery] = useState('');
  const [state, setState] = useState({ loading: true, rows: [], error: '' });

  useEffect(() => {
    let active = true;
    const timer = setTimeout(() => {
      setState((current) => ({ ...current, loading: true }));
      apiClient.get('/sales/products', { params: { customerId: customer.id, q: query, limit: 30 } })
        .then(({ data }) => active && setState({ loading: false, rows: data, error: '' }))
        .catch((err) => active && setState({ loading: false, rows: [], error: toApiError(err).message }));
    }, 250);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [query, customer.id]);

  const setQuantity = (product, quantity) => {
    setCart((current) => {
      const next = { ...current };
      if (!quantity || Number(quantity) <= 0) {
        delete next[product.productId];
      } else {
        next[product.productId] = { ...product, quantity: String(quantity) };
      }
      return next;
    });
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between rounded-xl bg-stone-100 px-4 py-2 text-sm">
        <span className="font-medium text-stone-800">{customer.name}</span>
        <button type="button" onClick={onBack} className="font-medium text-orange-700">Change</button>
      </div>

      <input
        type="search"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        placeholder="Search product name or code"
        className="w-full rounded-xl border border-stone-300 px-4 py-3 text-base focus:border-orange-500 focus:outline-none focus:ring-2 focus:ring-orange-500/30"
      />
      {state.error && <Alert tone="error">{state.error}</Alert>}
      {state.loading && <Spinner label="Loading products" />}

      <ul className="space-y-3">
        {state.rows.map((product) => {
          const line = cart[product.productId];
          const quantity = Number(line?.quantity ?? 0);
          const over = quantity > Number(product.availableQuantity);
          return (
            <li key={product.productId} className="rounded-xl border border-stone-200 bg-white p-4">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <p className="text-base font-semibold text-stone-900">{product.name}</p>
                  <p className="text-xs text-stone-500">{product.sku} · GST {formatQuantity(product.gstRate)}%</p>
                </div>
                <p className="text-right">
                  <span className="block text-lg font-semibold text-stone-900">{formatMoney(product.unitPrice)}</span>
                  <span className="text-xs text-stone-500">per {product.unitCode}</span>
                </p>
              </div>
              <p className={`mt-2 text-sm ${product.inStock ? 'text-emerald-700' : 'text-rose-700'}`}>
                {product.inStock ? `${formatQuantity(product.availableQuantity)} ${product.unitCode} available` : 'Out of stock'}
              </p>
              <div className="mt-3 flex items-center gap-3">
                <button type="button" aria-label={`Decrease ${product.name}`} onClick={() => setQuantity(product, quantity - 1)} className="h-12 w-12 rounded-xl border border-stone-300 text-2xl">−</button>
                <input
                  type="number"
                  inputMode="numeric"
                  min="0"
                  step="1"
                  aria-label={`Quantity of ${product.name}`}
                  value={line?.quantity ?? ''}
                  placeholder="0"
                  onChange={(e) => setQuantity(product, e.target.value)}
                  className="h-12 w-24 rounded-xl border border-stone-300 text-center text-lg"
                />
                <button type="button" aria-label={`Increase ${product.name}`} onClick={() => setQuantity(product, quantity + 1)} className="h-12 w-12 rounded-xl border border-stone-300 text-2xl">+</button>
              </div>
              {over && (
                <p className="mt-2 text-sm text-amber-800">
                  Only {formatQuantity(product.availableQuantity)} in stock. The administrator will need to approve the balance.
                </p>
              )}
            </li>
          );
        })}
      </ul>
      {!state.loading && state.rows.length === 0 && <p className="text-sm text-stone-500">No products match.</p>}
    </div>
  );
}

function ReviewStep({ customer, lines, orderDate, setOrderDate, notes, setNotes, estimate, onBack, onSubmit, submitting }) {
  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-stone-200 bg-white p-4">
        <p className="text-sm text-stone-500">Customer</p>
        <p className="text-base font-semibold text-stone-900">{customer.name}</p>
        <p className="text-sm text-stone-600">{customer.stateName}</p>
      </div>

      <div className="rounded-xl border border-stone-200 bg-white">
        <ul className="divide-y divide-stone-100">
          {lines.map((line) => {
            const taxable = Number(line.quantity) * Number(line.unitPrice);
            return (
              <li key={line.productId} className="flex items-center justify-between gap-3 px-4 py-3">
                <div>
                  <p className="text-sm font-medium text-stone-900">{line.name}</p>
                  <p className="text-xs text-stone-500">{formatQuantity(line.quantity)} × {formatMoney(line.unitPrice)}</p>
                </div>
                <p className="text-sm font-semibold text-stone-900">{formatMoney(taxable + taxable * (Number(line.gstRate) / 100))}</p>
              </li>
            );
          })}
        </ul>
        <div className="flex items-center justify-between border-t border-stone-200 px-4 py-3">
          <span className="font-medium text-stone-700">Estimated total incl. GST</span>
          <span className="text-lg font-semibold text-stone-900">{formatMoney(estimate)}</span>
        </div>
      </div>
      <p className="text-xs text-stone-500">The final price and GST are calculated by the server when you submit.</p>

      <div className="grid gap-4 sm:grid-cols-2">
        <label className="block text-sm">
          <span className="mb-1 block font-medium text-stone-700">Order date</span>
          <input type="date" value={orderDate} onChange={(e) => setOrderDate(e.target.value)} className="w-full rounded-xl border border-stone-300 px-3 py-2.5" />
        </label>
        <label className="block text-sm">
          <span className="mb-1 block font-medium text-stone-700">Notes (optional)</span>
          <input value={notes} maxLength={500} onChange={(e) => setNotes(e.target.value)} className="w-full rounded-xl border border-stone-300 px-3 py-2.5" />
        </label>
      </div>

      <div className="fixed inset-x-0 bottom-0 border-t border-stone-200 bg-white px-4 py-3 shadow-lg">
        <div className="mx-auto flex max-w-2xl gap-3">
          <button type="button" onClick={onBack} disabled={submitting} className="rounded-xl border border-stone-300 px-4 py-3 text-base font-medium">Back</button>
          <button
            type="button"
            onClick={onSubmit}
            disabled={submitting || lines.length === 0 || !orderDate}
            className="flex-1 rounded-xl bg-orange-600 px-4 py-3 text-base font-semibold text-white disabled:opacity-60"
          >
            {submitting ? 'Submitting…' : 'Submit order'}
          </button>
        </div>
      </div>
    </div>
  );
}

function StickyBar({ count, estimate, action, onAction }) {
  if (!count) return null;
  return (
    <div className="fixed inset-x-0 bottom-0 border-t border-stone-200 bg-white px-4 py-3 shadow-lg">
      <div className="mx-auto flex max-w-2xl items-center justify-between gap-3">
        <div>
          <p className="text-sm text-stone-600">{count} product{count === 1 ? '' : 's'}</p>
          <p className="text-base font-semibold text-stone-900">{formatMoney(estimate)} <span className="text-xs font-normal text-stone-500">est. incl. GST</span></p>
        </div>
        {action && (
          <button type="button" onClick={onAction} className="rounded-xl bg-orange-600 px-5 py-3 text-base font-semibold text-white">{action}</button>
        )}
      </div>
    </div>
  );
}
