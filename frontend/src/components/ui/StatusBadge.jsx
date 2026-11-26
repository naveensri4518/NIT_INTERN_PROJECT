const STATUS_STYLES = {
  DRAFT: ['Draft', 'bg-amber-50 text-amber-800 ring-amber-200'],
  SUBMITTED: ['Waiting for approval', 'bg-amber-50 text-amber-800 ring-amber-200'],
  APPROVED: ['Approved', 'bg-emerald-50 text-emerald-800 ring-emerald-200'],
  INVOICED: ['Invoiced', 'bg-sky-50 text-sky-800 ring-sky-200'],
  REJECTED: ['Rejected', 'bg-rose-50 text-rose-800 ring-rose-200'],
  CANCELLED: ['Cancelled', 'bg-rose-50 text-rose-800 ring-rose-200'],
  ISSUED: ['Issued', 'bg-orange-50 text-orange-800 ring-orange-200'],
  PAID: ['Paid', 'bg-emerald-50 text-emerald-800 ring-emerald-200'],
  PENDING: ['Pending', 'bg-amber-50 text-amber-800 ring-amber-200'],
  ACTIVE: ['Active', 'bg-emerald-50 text-emerald-800 ring-emerald-200'],
  INACTIVE: ['Inactive', 'bg-stone-100 text-stone-700 ring-stone-200'],
  RECEIVED: ['Received', 'bg-emerald-50 text-emerald-800 ring-emerald-200'],
  PLANNED: ['Planned', 'bg-amber-50 text-amber-800 ring-amber-200'],
  IN_PROGRESS: ['In progress', 'bg-orange-50 text-orange-800 ring-orange-200'],
  COMPLETED: ['Completed', 'bg-emerald-50 text-emerald-800 ring-emerald-200'],
  PARTIALLY_DISPATCHED: ['Partly dispatched', 'bg-orange-50 text-orange-800 ring-orange-200'],
  DISPATCHED: ['Dispatched', 'bg-emerald-50 text-emerald-800 ring-emerald-200'],
  DELIVERED: ['Delivered', 'bg-emerald-50 text-emerald-800 ring-emerald-200'],
  PENDING_APPROVAL: ['Pending approval', 'bg-amber-50 text-amber-800 ring-amber-200'],
  AWAITING_APPROVAL: ['Awaiting approval', 'bg-amber-50 text-amber-800 ring-amber-200'],
};

export default function StatusBadge({ status }) {
  const [label, style] = STATUS_STYLES[status] ?? [String(status ?? '—'), 'bg-stone-100 text-stone-700 ring-stone-200'];
  return (
    <span className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-medium ring-1 ring-inset ${style}`}>
      {label}
    </span>
  );
}
