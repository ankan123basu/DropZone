import { useQuery } from '@tanstack/react-query';
import { api } from '../api/endpoints.ts';
import { ErrorNote, Loading, Tag } from '../components/ui.tsx';
import { useTitle } from '../hooks/useTitle.ts';
import { dropLook } from '../lib/boxes.ts';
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
      <h1 className="display text-4xl sm:text-5xl">My orders</h1>
      {orders.isPending && <Loading />}
      {!orders.data && <ErrorNote error={orders.error} onPage />}
      {orders.data?.length === 0 && (
        <p className="mt-6 text-lg">
          Nothing here yet. <Link href="/" className="font-bold underline">See the drops</Link>
        </p>
      )}
      <ul className="mt-8 space-y-5">
        {orders.data?.map((order) => (
          <li key={order.id}>
            <Link href={`/orders/${order.id}`} className="pressable grid items-center gap-x-6 gap-y-1 border-3 border-ink p-4 drop-edge sm:grid-cols-[2fr_1fr_1fr_1.2fr]" style={{ '--edge': dropLook(order.productName).color } as React.CSSProperties}>
              <span className="text-xl font-bold">{order.productName}</span>
              <span>{price(order.amountPaise)}</span>
              <span>{dateTime(order.createdAt)}</span>
              <Tag tone={order.status === 'PAID' ? 'go' : order.status === 'PENDING_PAYMENT' ? 'wait' : 'plain'}>
                {ORDER_STATUS[order.status]}
              </Tag>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
