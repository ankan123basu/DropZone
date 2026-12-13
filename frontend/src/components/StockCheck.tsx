import { useQuery } from '@tanstack/react-query';
import { api } from '../api/endpoints.ts';
import type { SaleCheck } from '../api/types.ts';
import { pairs } from '../lib/format.ts';
import { Button, ErrorNote, Loading } from './ui.tsx';

/** Compares the stock in Redis with the orders in Postgres. */
export function StockCheck() {
  const check = useQuery({ queryKey: ['reconciliation'], queryFn: api.reconciliation, refetchInterval: 30_000 });
  if (check.isPending) return <Loading />;
  if (!check.data) return <ErrorNote error={check.error} onDark />;

  const { sales, checkedAt } = check.data;
  const problems = sales.filter((sale) => sale.result !== 'BALANCED');
  return (
    <div className="text-lg">
      <div role="status">
        {problems.length === 0 ? (
          <p><strong className="text-go">Every pair is accounted for.</strong> {counted(sales.length)} checked.</p>
        ) : (
          <>
            <p><strong className="text-stop">{problems.length} of {counted(sales.length)} {problems.length === 1 ? 'does' : 'do'} not add up.</strong></p>
            <ul className="mt-3">
              {problems.map((sale) => (
                <li key={sale.saleId} className="border-t-2 border-wall py-3">
                  <strong>{sale.productName}</strong>: {describe(sale)}
                </li>
              ))}
            </ul>
          </>
        )}
      </div>
      <p className="mt-2 text-dust">
        For each drop, the pairs on the shelf, the open reservations and the orders must add up to its stock.
        Last checked at {new Date(checkedAt).toLocaleTimeString()}.
      </p>
      {check.isRefetchError && <ErrorNote error={check.error} onDark />}
      <div className="mt-4">
        <Button tone="quiet" onClick={() => void check.refetch()} disabled={check.isFetching}>Check now</Button>
      </div>
    </div>
  );
}

const counted = (drops: number) => `${drops} ${drops === 1 ? 'drop' : 'drops'}`;

function describe(sale: SaleCheck) {
  switch (sale.result) {
    case 'OVERSOLD': return `${pairs(sale.difference)} more than exist were sold or are on sale.`;
    case 'MISSING_UNITS': return `${pairs(-sale.difference)} can not be bought. This can last a minute after a crash.`;
    case 'NOT_IN_REDIS': return 'the live stock was lost, so nobody can buy. Start the drop over.';
    default: return 'fine';
  }
}
