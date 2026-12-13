import type { SaleStats } from '../api/types.ts';

// Checked for contrast on the wall colour and for the common kinds of colour blindness.
const PARTS = [
  { label: 'Paid', color: '#3fae86', statuses: ['PAID'] },
  { label: 'Waiting for payment', color: '#d98a1f', statuses: ['PENDING_PAYMENT'] },
  { label: 'Expired or cancelled', color: '#7d8fe0', statuses: ['EXPIRED', 'CANCELLED'] },
] as const;

export function OrderBar({ orders }: { orders: SaleStats['orders'] }) {
  const parts = PARTS.map((part) => ({ ...part, count: part.statuses.reduce((sum, status) => sum + (orders[status] ?? 0), 0) }));
  const total = parts.reduce((sum, part) => sum + part.count, 0);
  return (
    <div>
      <h2 className="text-xl font-bold">Orders</h2>
      <div className="mt-3 flex h-5 gap-[2px]" aria-hidden="true">
        {total === 0 && <div className="flex-1 rounded-[4px] bg-shelf/50" />}
        {parts.filter((part) => part.count > 0).map((part) => (
          <div
            key={part.label} title={`${part.label}: ${part.count}`} className="min-w-1 first:rounded-l-[4px] last:rounded-r-[4px]"
            style={{ background: part.color, flexGrow: part.count, flexBasis: 0 }}
          />
        ))}
      </div>
      <dl className="mt-3 space-y-1">
        {parts.map((part) => (
          <div key={part.label} className="flex items-center gap-3">
            <span className="size-3 rounded-[2px]" style={{ background: part.color }} />
            <dt className="text-dust">{part.label}</dt>
            <dd className="ml-auto font-bold">{part.count.toLocaleString('en-IN')}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}
