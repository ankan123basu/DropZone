import { useQuery } from '@tanstack/react-query';
import { api } from '../api/endpoints.ts';
import type { Sale } from '../api/types.ts';
import { Shelf } from '../components/Shelf.tsx';
import { Sneaker } from '../components/Sneaker.tsx';
import { ErrorNote, Loading } from '../components/ui.tsx';
import { useNow } from '../hooks/useNow.ts';
import { useStockStream } from '../hooks/useStockStream.ts';
import { useTitle } from '../hooks/useTitle.ts';
import { boxColor } from '../lib/boxes.ts';
import { duration, price } from '../lib/format.ts';
import { Link } from '../lib/router.tsx';

export function HomePage() {
  useTitle(undefined);
  const now = useNow();
  const sales = useQuery({ queryKey: ['sales'], queryFn: api.sales, refetchInterval: 15_000 });

  if (sales.isPending) return <Loading />;
  if (sales.isError && !sales.data) return <ErrorNote error={sales.error} onDark />;

  const open = sales.data.filter((sale) => Date.parse(sale.endsAt) > now);
  const started = (sale: Sale) => Date.parse(sale.startsAt) <= now;
  // The drop that opened last, or else the next one to open.
  const featured = open.filter(started).at(-1) ?? open[0];

  if (!featured) {
    return (
      <div className="py-16">
        <h1 className="display text-6xl">No drops right now</h1>
        <p className="mt-4 text-lg text-dust">New drops appear here on their own, so you can leave this page open.</p>
      </div>
    );
  }
  const others = open.filter((sale) => sale !== featured);

  return (
    <>
      <Featured sale={featured} now={now} />
      {others.length > 0 && (
        <section className="mt-20">
          <h2 className="display text-3xl">More drops</h2>
          <ul className="mt-4">
            {others.map((sale) => (
              <li key={sale.id} className="border-t-2 border-wall">
                <Link href={`/drops/${sale.id}`} className="flex flex-wrap items-center gap-x-5 gap-y-1 py-4 hover:bg-wall">
                  <span className="h-5 w-8 border-t-[5px] border-white/40" style={{ background: boxColor(sale.product.name) }} />
                  <span className="text-xl font-bold">{sale.product.name}</span>
                  <span className="text-dust">{price(sale.product.pricePaise)}</span>
                  <span className="ml-auto">
                    {started(sale) ? `Open for another ${duration(Date.parse(sale.endsAt) - now)}` : `Opens in ${duration(Date.parse(sale.startsAt) - now)}`}
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}

function Featured({ sale, now }: { sale: Sale; now: number }) {
  const live = useStockStream(sale.id);
  const opensIn = Date.parse(sale.startsAt) - now;
  return (
    <section className="grid grid-cols-1 items-center gap-x-12 gap-y-8 pt-6 lg:grid-cols-[3fr_2fr]">
      <Sneaker product={sale.product} className="lg:order-2" />
      <div>
        <h1 className="display text-6xl sm:text-8xl">{sale.product.name}</h1>
        <p className="mt-4 text-xl">
          {price(sale.product.pricePaise)}
          <span className="text-dust">{opensIn > 0 ? `, opens in ${duration(opensIn)}` : ', open now'}</span>
        </p>
        <Link
          href={`/drops/${sale.id}`}
          className="mt-6 inline-flex min-h-14 items-center rounded-sm bg-go px-7 text-xl font-bold text-ink hover:bg-white"
        >
          {live?.stock === 0 ? 'See the drop' : opensIn > 0 ? 'Get ready' : 'Go to the drop'}
        </Link>
      </div>
      <div className="lg:order-3 lg:col-span-2">
        <Shelf productName={sale.product.name} totalStock={sale.totalStock} stock={live?.stock ?? null} wide />
      </div>
    </section>
  );
}
