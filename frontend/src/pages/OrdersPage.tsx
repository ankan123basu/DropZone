import { useQuery } from '@tanstack/react-query';
import { api } from '../api/endpoints.ts';
import { ErrorNote, Loading } from '../components/ui.tsx';
import { useTitle } from '../hooks/useTitle.ts';
import { dateTime, price } from '../lib/format.ts';
import { ORDER_STATUS } from '../lib/orderStatus.ts';
import { Link } from '../lib/router.tsx';
import { useSession } from '../lib/session.ts';

export function OrdersPage() {
  useTitle('My orders');
  const session = useSession();
  const orders = useQuery({ queryKey: ['orders', session?.userId], queryFn: api.orders, refetchInterval: 5000 });

  return (
    <div className="pt-6">
      <h1 className="display text-5xl sm:text-6xl">My orders</h1>
      {orders.isPending && <Loading />}
      {!orders.data && <ErrorNote error={orders.error} onDark />}
      {orders.data?.length === 0 && (
        <p className="mt-6 text-lg text-dust">
          Nothing here yet. <Link href="/" className="font-bold text-paper underline">See the drops</Link>
        </p>
      )}
      <ul className="mt-8">
        {orders.data?.map((order) => (
          <li key={order.id} className="border-t-2 border-wall">
            <Link href={`/orders/${order.id}`} className="grid gap-x-6 gap-y-1 py-4 hover:bg-wall sm:grid-cols-[2fr_1fr_1fr_1fr]">
              <span className="text-xl font-bold">{order.productName}</span>
              <span>{price(order.amountPaise)}</span>
              <span className="text-dust">{dateTime(order.createdAt)}</span>
              <span className={order.status === 'PAID' ? 'text-go' : order.status === 'PENDING_PAYMENT' ? 'font-bold' : 'text-dust'}>
                {ORDER_STATUS[order.status]}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
