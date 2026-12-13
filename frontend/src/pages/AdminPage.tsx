import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { type FormEvent, useRef, useState } from 'react';
import { serverNow } from '../api/client.ts';
import { api } from '../api/endpoints.ts';
import { ApiError } from '../api/errors.ts';
import type { SaleStats } from '../api/types.ts';
import { StockCheck } from '../components/StockCheck.tsx';
import { Button, ErrorNote, Field, Label, Loading } from '../components/ui.tsx';
import { useTitle } from '../hooks/useTitle.ts';
import { dateTime, pairs, parsePrice } from '../lib/format.ts';
import { Link } from '../lib/router.tsx';

export function AdminPage() {
  useTitle('Admin');
  return (
    <div className="grid grid-cols-1 gap-12 pt-6 lg:grid-cols-2">
      <section>
        <h1 className="display mb-6 text-5xl">New drop</h1>
        <NewDrop />
      </section>
      <section>
        <h2 className="display mb-6 text-5xl">Recent drops</h2>
        <RecentDrops />
      </section>
      <section className="lg:col-span-2">
        <h2 className="display mb-6 text-5xl">Stock check</h2>
        <StockCheck />
      </section>
    </div>
  );
}

function NewDrop() {
  const queryClient = useQueryClient();
  const [priceError, setPriceError] = useState<string>();
  // If the second of the two requests fails, the next try must not create the product again.
  const savedProduct = useRef<{ form: string; id: string } | null>(null);

  const create = useMutation({
    mutationFn: async ({ form, pricePaise }: { form: FormData; pricePaise: number }) => {
      const text = (name: string) => String(form.get(name)).trim();
      const product = {
        name: text('name'), description: text('description') || null, imageUrl: text('imageUrl') || null, pricePaise,
      };
      const fingerprint = JSON.stringify(product);
      if (savedProduct.current?.form !== fingerprint) {
        savedProduct.current = { form: fingerprint, id: (await api.createProduct(product)).id };
      }
      const startsAt = serverNow() + Number(text('startsIn')) * 60_000;
      const sale = await api.createSale({
        productId: savedProduct.current.id,
        totalStock: Number(text('stock')),
        perUserLimit: Number(text('limit')),
        startsAt: new Date(startsAt).toISOString(),
        endsAt: new Date(startsAt + Number(text('lasts')) * 60_000).toISOString(),
      });
      savedProduct.current = null;
      return sale;
    },
    onSuccess: () => Promise.all([
      queryClient.invalidateQueries({ queryKey: ['stats'] }),
      queryClient.invalidateQueries({ queryKey: ['sales'] }),
    ]),
  });

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const pricePaise = parsePrice(String(form.get('price')));
    setPriceError(pricePaise === null ? 'Enter a price such as 12,999 or 499.50' : undefined);
    if (pricePaise !== null) create.mutate({ form, pricePaise });
  }

  const fieldErrors = create.error instanceof ApiError ? create.error.fieldErrors : [];
  const fieldError = (name: string) => fieldErrors.find((e) => e.field === name)?.message;

  return (
    <Label>
      <form onSubmit={onSubmit} className="space-y-5">
        <Field label="Shoe name" name="name" required maxLength={200} error={fieldError('name')} />
        <Field label="Description (optional)" name="description" maxLength={5000} error={fieldError('description')} />
        <Field label="Photo link (optional)" name="imageUrl" type="url" hint="Without one, the page shows a drawing" error={fieldError('imageUrl')} />
        <div className="grid grid-cols-2 gap-4">
          <Field label="Price in ₹" name="price" inputMode="decimal" required error={priceError} />
          <Field label="Pairs" name="stock" type="number" min={1} max={1_000_000} defaultValue={100} required error={fieldError('totalStock')} />
          <Field label="Pairs per person" name="limit" type="number" min={1} max={100} defaultValue={1} required error={fieldError('perUserLimit')} />
          <Field label="Opens in (minutes)" name="startsIn" type="number" min={0} max={10_080} defaultValue={2} required />
          <Field label="Stays open (minutes)" name="lasts" type="number" min={1} max={10_080} defaultValue={60} required />
        </div>
        <ErrorNote error={create.error} />
        <Button type="submit" className="w-full" disabled={create.isPending}>Create drop</Button>
        {create.data && (
          <p role="status">
            Created. <Link href={`/drops/${create.data.id}`} className="font-bold underline">View {create.data.product.name}</Link>
          </p>
        )}
      </form>
    </Label>
  );
}

function RecentDrops() {
  const stats = useQuery({ queryKey: ['stats'], queryFn: api.stats, refetchInterval: 5000 });
  if (stats.isPending) return <Loading />;
  if (!stats.data) return <ErrorNote error={stats.error} onDark />;
  if (stats.data.sales.length === 0) return <p className="text-lg text-dust">No drops yet. Create one with the form.</p>;
  return (
    <>
      <p className="mb-4 text-dust">
        Starting over closes a drop and opens an identical one 30 seconds later. Its orders stay as they are.
      </p>
      <ul>{stats.data.sales.map((sale) => <RecentDrop key={sale.saleId} sale={sale} />)}</ul>
    </>
  );
}

function RecentDrop({ sale }: { sale: SaleStats }) {
  const queryClient = useQueryClient();
  const [asking, setAsking] = useState(false);
  const reset = useMutation({
    mutationFn: () => api.resetSale(sale.saleId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['stats'] }),
    onSettled: () => setAsking(false),
  });
  const status = { SCHEDULED: `Opens ${dateTime(sale.startsAt)}`, LIVE: 'Open', ENDED: 'Over' }[sale.status];

  return (
    <li className="border-t-2 border-wall py-4">
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <div className="mr-auto">
          <Link href={`/drops/${sale.saleId}`} className="text-xl font-bold underline-offset-4 hover:underline">{sale.productName}</Link>
          <p className="text-dust">{status}, {sale.stock === null ? pairs(sale.totalStock) : `${sale.stock} of ${pairs(sale.totalStock)} left`}</p>
        </div>
        {sale.status !== 'SCHEDULED' && !asking && (
          <Button tone="quiet" onClick={() => setAsking(true)} disabled={reset.isPending}>Start over</Button>
        )}
        {asking && (
          <>
            <Button tone="box" onClick={() => reset.mutate()} disabled={reset.isPending} autoFocus>Close it and start over</Button>
            <Button tone="quiet" onClick={() => setAsking(false)}>Keep it</Button>
          </>
        )}
      </div>
      <ErrorNote error={reset.error} onDark />
      {reset.data && (
        <p role="status" className="mt-2">
          Started over. <Link href={`/drops/${reset.data.id}`} className="font-bold underline">View the new drop</Link>
        </p>
      )}
    </li>
  );
}
