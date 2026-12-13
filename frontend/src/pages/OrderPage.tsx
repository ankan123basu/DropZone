import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { api } from '../api/endpoints.ts';
import { ApiError } from '../api/errors.ts';
import type { Order } from '../api/types.ts';
import { LoadError } from '../components/NotFound.tsx';
import { Button, ErrorNote, Label, Loading } from '../components/ui.tsx';
import { useNow } from '../hooks/useNow.ts';
import { useTitle } from '../hooks/useTitle.ts';
import { dateTime, duration, pairs, price } from '../lib/format.ts';
import { runOnce } from '../lib/purchaseKeys.ts';
import { Link } from '../lib/router.tsx';

export function OrderPage({ orderId }: { orderId: string }) {
  useTitle('Your order');
  const order = useQuery({
    queryKey: ['order', orderId],
    queryFn: () => api.order(orderId),
    refetchInterval: ({ state }) => (state.data?.status === 'PENDING_PAYMENT' ? 3000 : false),
  });

  if (order.isPending) return <Loading />;
  if (!order.data) return <LoadError error={order.error} what="order" />;
  const { productName, quantity, amountPaise, createdAt, saleId } = order.data;

  return (
    <div className="mx-auto max-w-xl pt-6">
      <h1 className="display text-5xl sm:text-6xl">{productName}</h1>
      <Label className="mt-6">
        <dl className="mb-6 grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 border-b-2 border-ink/15 pb-6 text-lg">
          <dt className="text-soft-ink">Quantity</dt><dd>{pairs(quantity)}</dd>
          <dt className="text-soft-ink">Total</dt><dd>{price(amountPaise)}</dd>
          <dt className="text-soft-ink">Ordered</dt><dd>{dateTime(createdAt)}</dd>
        </dl>
        <Payment order={order.data} />
      </Label>
      <p className="mt-6 flex flex-wrap gap-x-6 gap-y-2">
        <Link href="/orders" className="underline">All my orders</Link>
        <Link href={`/drops/${saleId}`} className="underline">Back to the drop</Link>
      </p>
    </div>
  );
}

function Payment({ order }: { order: Order }) {
  const now = useNow();
  const queryClient = useQueryClient();
  const pay = useMutation({
    mutationFn: () => runOnce(`pay:${order.id}`, (key) => api.pay(order.id, key)),
    // Also after an error such as ORDER_EXPIRED, because the order then looks different from what this page shows.
    onSettled: () => Promise.all([
      queryClient.invalidateQueries({ queryKey: ['order', order.id] }),
      queryClient.invalidateQueries({ queryKey: ['orders'] }),
    ]),
  });

  const left = order.payBefore ? Date.parse(order.payBefore) - now : 0;
  const timeOver = order.status === 'PENDING_PAYMENT' && left <= 0;
  useEffect(() => {
    if (timeOver) void queryClient.invalidateQueries({ queryKey: ['orders'] });
  }, [timeOver, queryClient]);

  if (order.status === 'PAID') {
    return <Outcome title="Paid">The pair is yours. This is a demo, so no money was taken and nothing will be shipped.</Outcome>;
  }
  if (order.status === 'CANCELLED') {
    return <Outcome title="Cancelled">This order could not be completed. You were not charged.</Outcome>;
  }
  if (order.status === 'EXPIRED' || timeOver) {
    return <Outcome title="Time ran out">The pair went back on the shelf. You were not charged.</Outcome>;
  }
  const error = pay.error instanceof ApiError && pay.error.code === 'ORDER_ALREADY_PAID' ? null : pay.error;
  return (
    <div className="space-y-5">
      <div>
        <p className="text-lg">Your pair is held for another</p>
        <p className="display mt-1 text-7xl" role="timer">{duration(left)}</p>
      </div>
      <ErrorNote error={error} />
      <Button className="w-full text-xl" onClick={() => pay.mutate()} disabled={pay.isPending}>
        {pay.isPending ? 'Paying…' : `Pay ${price(order.amountPaise)}`}
      </Button>
      <p className="text-soft-ink">Demo payment. No card is needed and no money is taken.</p>
    </div>
  );
}

function Outcome({ title, children }: { title: string; children: string }) {
  return (
    <div role="status">
      <h2 className="display text-5xl">{title}</h2>
      <p className="mt-3 text-lg">{children}</p>
    </div>
  );
}
