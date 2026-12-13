import { useQuery } from '@tanstack/react-query';
import { api } from '../api/endpoints.ts';
import type { Sale } from '../api/types.ts';
import { Shelf } from '../components/Shelf.tsx';
import { Sneaker } from '../components/Sneaker.tsx';
import { BUTTON, ErrorNote, Loading } from '../components/ui.tsx';
import { useNow } from '../hooks/useNow.ts';
import { useStockStream } from '../hooks/useStockStream.ts';
import { useDropColor } from '../hooks/useDropColor.ts';
import { useTitle } from '../hooks/useTitle.ts';
import { dropLook } from '../lib/boxes.ts';
import { duration, price } from '../lib/format.ts';
import { Link } from '../lib/router.tsx';

const INTRO = 'Limited sneakers. Join the line, get your turn, buy your pair.';

export function HomePage() {
  useTitle(undefined);
  const now = useNow();
  const sales = useQuery({ queryKey: ['sales'], queryFn: api.sales, refetchInterval: 15_000 });

  if (sales.isPending) return <Loading />;
  if (sales.isError && !sales.data) return <ErrorNote error={sales.error} onPage />;

  const open = sales.data.filter((sale) => Date.parse(sale.endsAt) > now);
  const started = (sale: Sale) => Date.parse(sale.startsAt) <= now;
  // The drop that opened last, or else the next one to open.
  const featured = open.filter(started).at(-1) ?? open[0];

  if (!featured) {
    return (
      <div className="py-16">
        <h1 className="display text-5xl sm:text-6xl">No drops right now</h1>
        <p className="mt-6 text-xl">{INTRO}</p>
        <p className="mt-2 text-lg">New drops appear here on their own, so you can leave this page open.</p>
      </div>
    );
  }
  const others = open.filter((sale) => sale !== featured);

  return (
    <>
      <p className="mb-5 text-xl font-bold">{INTRO}</p>
      <Featured sale={featured} now={now} />
      {others.length > 0 && (
        <section className="mt-16">
          <h2 className="display text-3xl">More drops</h2>
          <ul className="mt-6 space-y-5">
            {others.map((sale) => (
              <li key={sale.id}>
                <Link href={`/drops/${sale.id}`} className="pressable flex flex-wrap items-center gap-x-5 gap-y-1 border-3 border-ink p-4 drop-edge" style={{ '--edge': dropLook(sale.product.name).color } as React.CSSProperties}>
                  <span className="text-xl font-bold">{sale.product.name}</span>
                  <span>{price(sale.product.pricePaise)}</span>
                  <span className="ml-auto font-bold">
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
  useDropColor(dropLook(sale.product.name).color);
  return (
    <section className="grid grid-cols-1 items-center gap-x-12 gap-y-6 pt-2 lg:grid-cols-[5fr_6fr]">
      <Sneaker product={sale.product} className="lg:order-2" />
      <div>
        <h1 className="display text-5xl sm:text-7xl">{sale.product.name}</h1>
        <p className="mt-6 flex flex-wrap text-xl font-bold">
          <span className="border-3 border-ink bg-paper px-3 py-1">{price(sale.product.pricePaise)}</span>
          <span className="-ml-[3px] border-3 border-ink bg-ink px-3 py-1 text-paper">{opensIn > 0 ? `Opens in ${duration(opensIn)}` : 'Open now'}</span>
        </p>
        <Link
          href={`/drops/${sale.id}`}
          className={`${BUTTON} mt-6 min-h-16 bg-go px-8`}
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
