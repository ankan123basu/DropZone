import { memo } from 'react';
import { boxesLeft, dropLook, leavingOrder, planShelf } from '../lib/boxes.ts';
import { pairs } from '../lib/format.ts';

interface Props {
  productName: string;
  totalStock: number;
  /** Null while unknown. The shelf is then drawn full but dimmed. */
  stock: number | null;
  /** For a shelf across the whole page */
  wide?: boolean;
}

/** The live stock as boxes on a shelf. A box leaves when its pair is sold and comes back when a pair is released. */
export const Shelf = memo(function Shelf({ productName, totalStock, stock, wide = false }: Props) {
  const plan = planShelf(totalStock, wide);
  const left = stock === null ? plan.boxes : boxesLeft(stock, plan);
  const order = leavingOrder(plan.boxes);
  const rows = Math.ceil(plan.boxes / plan.columns);

  return (
    <figure className="border-3 border-ink bg-paper p-4 shadow-hard sm:p-5">
      <div
        role="img"
        aria-label={stock === null ? 'Stock is loading' : `${stock} of ${pairs(totalStock)} left`}
        className={stock === null ? 'opacity-40' : ''}
        style={{ '--box': dropLook(productName).color } as React.CSSProperties}
      >
        {Array.from({ length: rows }, (_, row) => (
          <div
            key={row}
            className="grid gap-x-[0.9%] border-b-3 border-ink pt-2"
            style={{ gridTemplateColumns: `repeat(${plan.columns}, minmax(0, 1fr))` }}
          >
            {order.slice(row * plan.columns, (row + 1) * plan.columns).map((rank, i) => (
              <div key={i} className="unit" data-sold={rank >= left}>
                <div className="mx-[-4%] aspect-[6/1] border border-ink bg-paper sm:border-[1.5px]" />
                <div className="aspect-[2/1] border-x border-ink bg-(--box) sm:border-x-[1.5px]" />
              </div>
            ))}
          </div>
        ))}
      </div>
      <figcaption className="mt-4 text-lg">
        {stock === null ? 'Checking the shelf…' : (
          <><strong className="display text-3xl">{stock.toLocaleString('en-IN')}</strong> of {pairs(totalStock)} left</>
        )}
        {plan.pairsPerBox > 1 && `. Each box stands for ${pairs(plan.pairsPerBox)}.`}
      </figcaption>
    </figure>
  );
});
