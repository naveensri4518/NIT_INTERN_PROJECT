import { useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient from '../../services/apiClient';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import StatusBadge from '../../components/ui/StatusBadge';
import { formatDate, formatMoney } from '../../utils/format';
import { Field, inputClass, rowsOf, useLoader } from '../inventory/common';
import OrderDetailView from './OrderDetailView';

const STATUS_OPTIONS = [
  { value: '', label: 'All statuses' },
  { value: 'SUBMITTED', label: 'Waiting for approval' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'INVOICED', label: 'Invoiced' },
  { value: 'PARTIALLY_DISPATCHED', label: 'Partly dispatched' },
  { value: 'DISPATCHED', label: 'Dispatched' },
  { value: 'REJECTED', label: 'Rejected' },
];

/** A salesman's order history. The server returns only the orders the salesman created. */
export default function MyOrdersPage() {
  const [status, setStatus] = useState('');
  const [openId, setOpenId] = useState(null);

  const orders = useLoader(async () => {
    const params = { size: 100 };
    if (status) params.status = status;
    return (await apiClient.get('/sales-orders', { params })).data;
  }, [status]);

  const detail = useLoader(async () => {
    if (!openId) return null;
    return (await apiClient.get(`/sales-orders/${openId}`)).data;
  }, [openId]);

  const rows = rowsOf(orders.data);

  return (
    <section className="mx-auto max-w-3xl space-y-5">
      <PageHeader title="My orders" description="Every order you submitted, and where it is now." />

      <div className="flex flex-wrap items-end gap-3">
        <Field label="Status">
          <select className={inputClass} value={status} onChange={(e) => setStatus(e.target.value)}>
            {STATUS_OPTIONS.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
          </select>
        </Field>
        <Link to="/sales/new-order" className="rounded-lg bg-orange-600 px-4 py-2 text-sm font-semibold text-white">New order</Link>
        <Link to="/sales/customer-sales" className="rounded-lg border border-stone-300 px-4 py-2 text-sm font-medium">Customer sales</Link>
      </div>

      {orders.error && <Alert tone="error">{orders.error}</Alert>}
      {orders.loading && <Spinner label="Loading orders" />}
      {!orders.loading && rows.length === 0 && !orders.error && (
        <p className="rounded-lg border border-dashed border-stone-300 bg-white px-4 py-10 text-center text-sm text-stone-500">No orders yet.</p>
      )}

      <ul className="space-y-3">
        {rows.map((order) => (
          <li key={order.id}>
            <button
              type="button"
              onClick={() => setOpenId(order.id === openId ? null : order.id)}
              className={`w-full rounded-xl border bg-white px-4 py-3 text-left ${order.id === openId ? 'border-orange-500' : 'border-stone-200 hover:bg-stone-50'}`}
            >
              <div className="flex items-start justify-between gap-3">
                <div>
                  <p className="text-base font-semibold text-stone-900">{order.customerName}</p>
                  <p className="text-xs text-stone-500">{order.orderNo} · {formatDate(order.orderDate)}</p>
                </div>
                <StatusBadge status={order.status} />
              </div>
              <p className="mt-2 text-sm text-stone-700">{formatMoney(order.grandTotal)} incl. GST</p>
            </button>
          </li>
        ))}
      </ul>

      {openId && (
        <div className="rounded-xl border border-stone-200 bg-white p-4">
          {detail.loading && <Spinner label="Loading order" />}
          {detail.error && <Alert tone="error">{detail.error}</Alert>}
          {detail.data && <OrderDetailView order={detail.data} />}
        </div>
      )}
    </section>
  );
}
