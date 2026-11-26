import StatusBadge from '../../components/ui/StatusBadge';
import { formatDate, formatDateTime, formatMoney, formatQuantity } from '../../utils/format';
import { Td, Th } from '../inventory/common';

export const EVENT_LABELS = {
  SUBMITTED: 'Submitted',
  EDITED: 'Edited by administrator',
  APPROVED: 'Approved',
  PARTIALLY_APPROVED: 'Approved in part',
  REJECTED: 'Rejected',
  INVOICED: 'Invoiced',
  INVOICE_CANCELLED: 'Invoice cancelled',
  DISPATCHED: 'Dispatched in full',
  PARTIALLY_DISPATCHED: 'Dispatched in part',
};

/** Order lines, totals, status notes and history. Read-only. Used by salesmen and by the administrator's queue. */
export default function OrderDetailView({ order }) {
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-lg font-semibold text-stone-900">{order.orderNo}</p>
          <p className="text-sm text-stone-600">
            {order.customerName} · ordered {formatDate(order.orderDate)} · by {order.createdBy}
          </p>
        </div>
        <StatusBadge status={order.status} />
      </div>

      {order.status === 'REJECTED' && (
        <p className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-800">
          Rejected{order.rejectionReason ? `: ${order.rejectionReason}` : '.'}
        </p>
      )}
      {order.partialFulfilmentAuthorised && (
        <p className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900">
          Approved in part on the authority of {order.approvedBy}. Reason: {order.partialFulfilmentReason}.
          Quantities marked with an original were reduced to the stock available.
        </p>
      )}
      {order.invoiceNo && <p className="text-sm text-stone-700">Invoice {order.invoiceNo}</p>}

      <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white">
        <table className="min-w-full divide-y divide-stone-200 text-sm">
          <thead className="bg-stone-50">
            <tr>
              <Th>Product</Th>
              <Th align="right">Qty</Th>
              <Th align="right">Price</Th>
              <Th align="right">GST</Th>
              <Th align="right">Total</Th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {order.items.map((line) => (
              <tr key={line.id}>
                <Td>{line.sku} – {line.productName}</Td>
                <Td align="right">
                  {formatQuantity(line.quantity)} {line.unitCode}
                  {line.originalQuantity != null && (
                    <span className="block text-xs text-amber-800">was {formatQuantity(line.originalQuantity)}</span>
                  )}
                </Td>
                <Td align="right">
                  {formatMoney(line.unitPrice)}
                  {line.originalUnitPrice != null && (
                    <span className="block text-xs text-amber-800">list {formatMoney(line.originalUnitPrice)}</span>
                  )}
                </Td>
                <Td align="right">{line.gstRate}%</Td>
                <Td align="right">{formatMoney(line.lineTotal)}</Td>
              </tr>
            ))}
          </tbody>
          <tfoot className="bg-stone-50 text-sm">
            <tr>
              <td colSpan={4} className="px-4 py-2 text-right text-stone-600">Taxable</td>
              <td className="px-4 py-2 text-right">{formatMoney(order.taxableTotal)}</td>
            </tr>
            <tr>
              <td colSpan={4} className="px-4 py-2 text-right text-stone-600">GST</td>
              <td className="px-4 py-2 text-right">{formatMoney(order.taxTotal)}</td>
            </tr>
            <tr>
              <td colSpan={4} className="px-4 py-2 text-right font-semibold">Total</td>
              <td className="px-4 py-2 text-right font-semibold">{formatMoney(order.grandTotal)}</td>
            </tr>
          </tfoot>
        </table>
      </div>

      {order.events && (
        <div>
          <h3 className="mb-2 text-sm font-semibold text-stone-800">History</h3>
          <ol className="space-y-3 border-l-2 border-stone-200 pl-4">
            {order.events.map((event, index) => (
              <li key={`${event.occurredAt}-${index}`} className="text-sm">
                <p className="font-medium text-stone-900">{EVENT_LABELS[event.eventType] ?? event.eventType}</p>
                <p className="text-xs text-stone-500">{formatDateTime(event.occurredAt)} · {event.actor}</p>
                {event.details && <p className="text-stone-700">{event.details}</p>}
              </li>
            ))}
          </ol>
        </div>
      )}
    </div>
  );
}
