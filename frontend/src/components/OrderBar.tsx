import type { SaleStats } from '../api/types.ts';

// Checked for the common kinds of colour blindness. The outlines make up for the orange being pale on white.
const PARTS = [
  { label: 'Paid', color: '#118a55', statuses: ['PAID'] },
  { label: 'Waiting for payment', color: '#f59a1b', statuses: ['PENDING_PAYMENT'] },
  { label: 'Expired or cancelled', color: '#4f6bed', statuses: ['EXPIRED', 'CANCELLED'] },
] as const;

export function OrderBar({ orders }: { orders: SaleStats['orders'] }) {
  const parts = PARTS.map((part) => ({ ...part, count: part.statuses.reduce((sum, status) => sum + (orders[status] ?? 0), 0) }));
  return (
    <div>
      <h2 className="text-xl font-bold">Orders</h2>
      <div className="mt-3 flex h-8 border-3 border-ink bg-[#eee]" aria-hidden="true">
        {parts.filter((part) => part.count > 0).map((part) => (
          <div
            key={part.label} title={`${part.label}: ${part.count}`} className="min-w-1 not-last:border-r-3 not-last:border-ink"
            style={{ background: part.color, flexGrow: part.count, flexBasis: 0 }}
          />
        ))}
      </div>
      <dl className="mt-3 space-y-1">
        {parts.map((part) => (
          <div key={part.label} className="flex items-center gap-3">
            <span className="size-4 border-2 border-ink" style={{ background: part.color }} />
            <dt>{part.label}</dt>
            <dd className="ml-auto font-bold">{part.count.toLocaleString('en-IN')}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}
