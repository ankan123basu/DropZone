import type { Product } from '../api/types.ts';
import { dropLook } from '../lib/boxes.ts';
import { ShoeDrawing } from './ShoeDrawing.tsx';

/** The product's photo, or a drawing if there is none. */
export function Sneaker({ product, className = '' }: { product: Product; className?: string }) {
  if (product.imageUrl) {
    return (
      <div className={`border-3 border-ink bg-paper p-4 shadow-hard ${className}`}>
        <img src={product.imageUrl} alt={product.name} className="max-h-96 w-full object-contain" />
      </div>
    );
  }
  return (
    <div className={`aspect-[3/2] p-[4%] ${className}`} role="group" aria-label={`Picture of ${product.name}`}>
      <ShoeDrawing version={dropLook(product.name).shoe} />
    </div>
  );
}
