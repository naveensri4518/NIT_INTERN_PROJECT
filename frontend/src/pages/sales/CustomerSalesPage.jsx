import { useState } from 'react';
import apiClient from '../../services/apiClient';
import PageHeader from '../../components/ui/PageHeader';
import Alert from '../../components/ui/Alert';
import Spinner from '../../components/ui/Spinner';
import { formatDate, formatMoney } from '../../utils/format';
import { EmptyRow, Field, Td, Th, buttonPrimary, cardClass, inputClass, useLoader } from '../inventory/common';

/**
 * Sales by customer. Approved and later orders count as sales. Pending counts orders still waiting for approval.
 * A salesman sees the customers of their own orders only.
 */
export default function CustomerSalesPage() {
  const [range, setRange] = useState({ from: '', to: '' });
  const [applied, setApplied] = useState({ from: '', to: '' });

  const sales = useLoader(async () => {
    const params = {};
    if (applied.from) params.from = applied.from;
    if (applied.to) params.to = applied.to;
    return (await apiClient.get('/sales-orders/customer-sales', { params })).data;
  }, [applied.from, applied.to]);

  const data = sales.data;

  return (
    <section className="space-y-6">
      <PageHeader title="Customer sales" description="Order value by customer. Rejected orders are left out." />

      <form
        className="flex flex-wrap items-end gap-4"
        onSubmit={(event) => {
          event.preventDefault();
          setApplied(range);
        }}
      >
        <Field label="From">
          <input type="date" className={inputClass} value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} />
        </Field>
        <Field label="To">
          <input type="date" className={inputClass} value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} />
        </Field>
        <button type="submit" className={buttonPrimary}>Apply</button>
      </form>

      {sales.error && <Alert tone="error">{sales.error}</Alert>}
      {sales.loading && <Spinner label="Loading sales" />}

      {data && (
        <>
          <div className="grid gap-4 sm:grid-cols-3">
            <div className={cardClass}>
              <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">Orders</p>
              <p className="mt-2 text-2xl font-semibold text-stone-900">{data.totalOrders}</p>
            </div>
            <div className={cardClass}>
              <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">Sales value</p>
              <p className="mt-2 text-2xl font-semibold text-stone-900">{formatMoney(data.totalSalesValue)}</p>
            </div>
            <div className={cardClass}>
              <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">Customers</p>
              <p className="mt-2 text-2xl font-semibold text-stone-900">{data.customers.length}</p>
            </div>
          </div>

          <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
            <table className="min-w-full divide-y divide-stone-200 text-sm">
              <thead className="bg-stone-50">
                <tr>
                  <Th>Customer</Th>
                  <Th>Type</Th>
                  <Th>State</Th>
                  <Th align="right">Orders</Th>
                  <Th align="right">Waiting</Th>
                  <Th align="right">Sales value</Th>
                  <Th>Last order</Th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {data.customers.length === 0 && <EmptyRow colSpan={7} text="No orders in this period." />}
                {data.customers.map((row) => (
                  <tr key={row.customerId} className="hover:bg-stone-50/70">
                    <Td>{row.customerName}</Td>
                    <Td>{row.customerType === 'DISTRIBUTOR' ? 'Distributor' : 'Retailer'}</Td>
                    <Td>{row.stateName}</Td>
                    <Td align="right">{row.orderCount}</Td>
                    <Td align="right">{row.pendingCount}</Td>
                    <Td align="right">{formatMoney(row.salesValue)}</Td>
                    <Td>{formatDate(row.lastOrderDate)}</Td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  );
}
