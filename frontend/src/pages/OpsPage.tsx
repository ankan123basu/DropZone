import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api } from '../api/endpoints.ts';
import { OrderBar } from '../components/OrderBar.tsx';
import { RateChart } from '../components/RateChart.tsx';
import { Shelf } from '../components/Shelf.tsx';
import { ErrorNote, Loading } from '../components/ui.tsx';
import { useRate } from '../hooks/useRate.ts';
import { useTitle } from '../hooks/useTitle.ts';
import { dateTime } from '../lib/format.ts';

export function OpsPage() {
  useTitle('Live dashboard');
  const [chosen, setChosen] = useState('');
  const stats = useQuery({
    queryKey: ['stats'], queryFn: api.stats, refetchInterval: 1000, refetchIntervalInBackground: true,
  });
  // Without a choice, the page follows the newest drop, so that it is already right when a load test creates one.
  const sale = stats.data?.sales.find((s) => s.saleId === chosen) ?? stats.data?.sales[0];
  const samples = useRate(sale?.saleId, sale?.reserved, stats.data && Date.parse(stats.data.at));

  if (stats.isPending) return <Loading />;
  if (!stats.data) return <ErrorNote error={stats.error} onDark />;
  if (!sale) return <p className="py-16 text-lg text-dust">No drops in the last hour. The dashboard starts when there is one.</p>;

  return (
    <div className="pt-6">
      <div className="flex flex-wrap items-end justify-between gap-x-8 gap-y-4">
        <h1 className="display text-5xl sm:text-6xl">{sale.productName}</h1>
        <label className="flex items-center gap-3">
          <span className="text-dust">Drop</span>
          <select
            value={chosen} onChange={(event) => setChosen(event.target.value)}
            className="min-h-11 max-w-72 rounded-sm bg-wall px-3"
          >
            <option value="">Always the newest</option>
            {stats.data.sales.map((s) => (
              <option key={s.saleId} value={s.saleId}>{s.productName}, {dateTime(s.startsAt)}</option>
            ))}
          </select>
        </label>
      </div>
      {stats.isError && <div className="mt-4"><ErrorNote error={new Error('No new numbers are arriving. These are the last ones.')} onDark /></div>}

      <div className="mt-8"><Shelf productName={sale.productName} totalStock={sale.totalStock} stock={sale.stock} wide /></div>

      <div className="mt-12 grid grid-cols-1 gap-x-12 gap-y-12 lg:grid-cols-[2fr_1fr]">
        <RateChart samples={samples} />
        <OrderBar orders={sale.orders} />
      </div>

      <dl className="mt-12 grid grid-cols-2 gap-x-6 gap-y-8 border-t-2 border-wall pt-8 lg:grid-cols-4">
        <Figure label="Waiting in line" value={sale.waiting} />
        <Figure label="Allowed to buy now" value={sale.admitted} />
        <Figure label="Reserved, order not written yet" value={sale.inFlight} />
        <Figure label="Events waiting to be sent" value={stats.data.outboxPending} />
      </dl>
    </div>
  );
}

function Figure({ label, value }: { label: string; value: number }) {
  return (
    <div className="flex flex-col-reverse justify-end">
      <dt className="mt-1 text-dust">{label}</dt>
      <dd className="display text-6xl">{value.toLocaleString('en-IN')}</dd>
    </div>
  );
}
