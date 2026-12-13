import { useQuery } from '@tanstack/react-query';
import { api } from '../api/endpoints.ts';
import { BuyPanel } from '../components/BuyPanel.tsx';
import { LoadError } from '../components/NotFound.tsx';
import { Shelf } from '../components/Shelf.tsx';
import { Sneaker } from '../components/Sneaker.tsx';
import { Loading } from '../components/ui.tsx';
import { useStockStream } from '../hooks/useStockStream.ts';
import { useDropColor } from '../hooks/useDropColor.ts';
import { useTitle } from '../hooks/useTitle.ts';
import { dropLook } from '../lib/boxes.ts';
import { price } from '../lib/format.ts';

export function DropPage({ saleId }: { saleId: string }) {
  const sale = useQuery({ queryKey: ['sale', saleId], queryFn: () => api.sale(saleId) });
  const live = useStockStream(sale.data?.id);
  useTitle(sale.data?.product.name);

  useDropColor(sale.data && dropLook(sale.data.product.name).color);

  if (sale.isPending) return <Loading />;
  if (!sale.data) return <LoadError error={sale.error} what="drop" />;
  const { product, totalStock, perUserLimit } = sale.data;

  return (
    <div className="grid grid-cols-1 gap-x-12 gap-y-8 pt-2 lg:grid-cols-[3fr_2fr]">
      <div className="max-lg:contents">
        <Sneaker product={product} />
        <div className="mt-8 max-lg:order-last max-lg:mt-0">
          <Shelf productName={product.name} totalStock={totalStock} stock={live?.stock ?? null} />
        </div>
      </div>
      <div>
        <h1 className="display text-5xl sm:text-6xl">{product.name}</h1>
        <p className="mt-4 w-fit border-3 border-ink bg-paper px-3 py-1 text-2xl font-bold">{price(product.pricePaise)}</p>
        {product.description && <p className="mt-3 max-w-prose text-lg">{product.description}</p>}
        <BuyPanel sale={sale.data} live={live} />
        <p className="mt-6">
          {perUserLimit === 1 ? 'One pair' : `Up to ${perUserLimit} pairs`} per person. You have 10 minutes to pay after buying.
        </p>
      </div>
    </div>
  );
}
