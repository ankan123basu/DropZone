import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { type ReactNode, useEffect, useState } from 'react';
import { api } from '../api/endpoints.ts';
import { ApiError } from '../api/errors.ts';
import type { QueueStatus, Sale, StockUpdate } from '../api/types.ts';
import { useNow } from '../hooks/useNow.ts';
import { duration } from '../lib/format.ts';
import { isUnresolved, markResolved, runOnce } from '../lib/purchaseKeys.ts';
import { Link, loginPath, navigate } from '../lib/router.tsx';
import { useSession } from '../lib/session.ts';
import { Button, ErrorNote, Label } from './ui.tsx';

/** The backend opens the queue when it loads the sale, one minute before the start. */
const QUEUE_OPENS_BEFORE_MS = 60_000;
const SLOW_ORDER_MS = 15_000;

/** Takes the buyer from the countdown through the line to the purchase. */
export function BuyPanel({ sale, live }: { sale: Sale; live: StockUpdate | null }) {
  const now = useNow();
  const session = useSession();
  const queryClient = useQueryClient();
  const [reservation, setReservation] = useState<{ id: string; at: number } | null>(null);

  const opensIn = Date.parse(sale.startsAt) - now;
  const ended = live?.status === 'ENDED' || Date.parse(sale.endsAt) <= now;
  const queueOpen = !ended && opensIn <= QUEUE_OPENS_BEFORE_MS;

  const queueKey = ['queue', sale.id, session?.userId];
  const queue = useQuery({
    queryKey: queueKey,
    queryFn: () => api.queueStatus(sale.id),
    enabled: session !== null && queueOpen,
    // Every second while waiting, also in a background tab: the title tells the buyer when it is their turn.
    refetchInterval: ({ state }) => (state.data?.state === 'WAITING' || state.error ? 1000 : 5000),
    refetchIntervalInBackground: true,
  });

  const purchase = `buy:${session?.userId}:${sale.id}`;

  const orders = useQuery({
    queryKey: ['orders', session?.userId],
    queryFn: api.orders,
    enabled: session !== null,
    // The worker creates the order a moment after the purchase was accepted. A purchase whose reply got lost may have
    // been accepted too, and the order is how the buyer finds out.
    refetchInterval: () => (reservation || isUnresolved(purchase) ? 700 : false),
  });

  const join = useMutation({
    mutationFn: () => api.joinQueue(sale.id),
    onSuccess: (status) => queryClient.setQueryData<QueueStatus>(queueKey, status),
  });

  const buy = useMutation({
    mutationFn: () => runOnce(purchase, (key) => api.purchase(sale.id, key)),
    onSuccess: ({ reservationId }) => setReservation({ id: reservationId, at: now }),
    onError: (error) => {
      if (error instanceof ApiError && error.code === 'NOT_ADMITTED') void queue.refetch();
      // Also starts the polling above if the outcome is unknown
      void orders.refetch();
    },
  });

  const newOrder = reservation && orders.data?.find((order) => order.reservationId === reservation.id);
  useEffect(() => {
    if (newOrder) navigate(`/orders/${newOrder.id}`);
  }, [newOrder]);

  const admittedFor = queue.data?.admittedUntil ? Date.parse(queue.data.admittedUntil) - now : 0;
  const admitted = queue.data?.state === 'ADMITTED' && admittedFor > 0;
  const soldOut = live?.stock === 0;
  const myTurn = admitted && !soldOut;
  useEffect(() => {
    if (!myTurn) return;
    const title = document.title;
    document.title = 'Your turn! Buy now';
    return () => {
      document.title = title;
    };
  }, [myTurn]);

  const mine = orders.data?.filter((o) => o.saleId === sale.id && (o.status === 'PAID' || o.status === 'PENDING_PAYMENT')) ?? [];
  const limitReached = mine.length >= sale.perUserLimit;
  useEffect(() => {
    if (limitReached) markResolved(purchase);
  }, [limitReached, purchase]);

  if (reservation) {
    return (
      <Panel title="It’s yours">
        <p role="status">
          {now - reservation.at < SLOW_ORDER_MS
            ? 'Your pair is reserved. Writing up your order…'
            : 'Your pair is reserved, but writing up the order is taking longer than usual. You can stay here or find it later in My orders.'}
        </p>
      </Panel>
    );
  }
  if (limitReached) {
    const unpaid = mine.find((order) => order.status === 'PENDING_PAYMENT');
    return (
      <Panel title={unpaid ? 'Your pair is waiting' : 'You got your pair'}>
        <p>{unpaid ? 'Pay for it before the time runs out.' : 'It is paid for. That is the most one person can buy in this drop.'}</p>
        <ActionLink href={`/orders/${(unpaid ?? mine[0]!).id}`}>{unpaid ? 'Pay now' : 'View order'}</ActionLink>
      </Panel>
    );
  }
  // Before "sold out": the last pair may be the one that this buyer has just reserved.
  if (session && (buy.isPending || isUnresolved(purchase))) {
    const tooFast = buy.error instanceof ApiError && buy.error.status === 429;
    return (
      <Panel title={buy.isPending ? 'Buying your pair' : tooFast ? 'Not bought yet' : 'No clear answer yet'}>
        {!buy.isPending && !tooFast && <p>Your purchase may have gone through. Trying again is safe, you will not buy twice.</p>}
        <ErrorNote error={buy.error} />
        <Button className="w-full text-xl" onClick={() => buy.mutate()} disabled={buy.isPending}>
          {buy.isPending ? 'Buying…' : 'Try again'}
        </Button>
      </Panel>
    );
  }
  if (ended) {
    return (
      <Panel title="This drop is over">
        <p>It closed for good. See what is dropping next.</p>
        <ActionLink href="/">See other drops</ActionLink>
      </Panel>
    );
  }
  if (!queueOpen) {
    return (
      <Panel title={duration(opensIn)}>
        <p>until the drop opens. You can get in line one minute before that.</p>
        {!session && <ActionLink href={loginPath()}>Log in to be ready</ActionLink>}
      </Panel>
    );
  }
  if (!session) {
    return (
      <Panel title={opensIn > 0 ? duration(opensIn) : soldOut ? 'Sold out' : 'Open now'}>
        <p>{soldOut ? 'A pair comes back when someone does not pay in time, and goes to the next in line.' : 'The line is open. Log in to take your place.'}</p>
        <ActionLink href={loginPath()}>Log in to join the line</ActionLink>
      </Panel>
    );
  }
  if (myTurn) {
    return (
      <Panel title="Your turn">
        <p>You have {duration(admittedFor)} to buy.</p>
        <ErrorNote error={buy.error} />
        <Button className="w-full text-xl" onClick={() => buy.mutate()} >
          Buy now
        </Button>
      </Panel>
    );
  }
  if (admitted || queue.data?.state === 'WAITING') {
    const position = queue.data?.position;
    return (
      <Panel title={soldOut ? 'Sold out' : `Number ${position?.toLocaleString('en-IN')} in line`}>
        <p role="status">
          {soldOut
            ? 'You are still in line. If someone does not pay in time, their pair goes to the next person. This page updates by itself.'
            : opensIn > 0
              ? `The drop opens in ${duration(opensIn)}. Your place is safe, even if you reload this page.`
              : 'Keep this page open. It tells you when it is your turn.'}
        </p>
      </Panel>
    );
  }
  // The turn ended, or it never began. The server says which when the buyer tries again.
  const missed = buy.error instanceof ApiError && buy.error.code === 'NOT_ADMITTED';
  return (
    <Panel title={missed ? 'Your turn ran out' : opensIn > 0 ? duration(opensIn) : soldOut ? 'Sold out' : 'Open now'}>
      <p>
        {missed ? 'Get in line again for another chance.'
          : soldOut ? 'A pair comes back when someone does not pay in time, and goes to the next in line.'
            : opensIn > 0 ? 'The line is open. First come, first served.'
              : 'Get in line, and buy when it is your turn.'}
      </p>
      <ErrorNote error={join.error} />
      <Button className="w-full text-xl" onClick={() => { buy.reset(); join.mutate(); }} disabled={join.isPending}>
        Join the line
      </Button>
    </Panel>
  );
}

function Panel({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Label className="mt-6">
      <h2 className="display text-5xl">{title}</h2>
      <div className="mt-4 space-y-5 text-lg">{children}</div>
    </Label>
  );
}

function ActionLink({ href, children }: { href: string; children: string }) {
  return (
    <Link href={href} className="flex min-h-12 items-center justify-center rounded-sm bg-ink px-5 text-xl font-bold text-paper hover:bg-wall">
      {children}
    </Link>
  );
}
