import { Component, lazy, type ReactNode, Suspense, useCallback, useEffect, useRef, useState } from 'react';
import type { Product } from '../api/types.ts';
import { dropLook } from '../lib/boxes.ts';
import { ShoeDrawing } from './ShoeDrawing.tsx';

const Shoe3D = lazy(() => import('./Shoe3D.tsx'));

/** The product's photo, or a 3D shoe if there is none. */
export function Sneaker({ product, className = '' }: { product: Product; className?: string }) {
  if (product.imageUrl) {
    return (
      <div className={`border-3 border-ink bg-paper p-4 shadow-hard ${className}`}>
        <img src={product.imageUrl} alt={product.name} className="max-h-96 w-full object-contain" />
      </div>
    );
  }
  return <Stage product={product} className={className} />;
}

function Stage({ product, className }: { product: Product; className: string }) {
  const box = useRef<HTMLDivElement>(null);
  const [wanted, setWanted] = useState(false);
  const [ready, setReady] = useState(false);
  const [visible, setVisible] = useState(true);
  const [turning, setTurning] = useState(() => !matchMedia('(prefers-reduced-motion: reduce)').matches);
  const showReady = useCallback(() => setReady(true), []);
  const showDrawing = useCallback(() => {
    setWanted(false);
    setReady(false);
  }, []);
  const { shoe, color } = dropLook(product.name);

  // The page comes first. On the day of a drop, the shoe must not compete with the Buy button for the connection.
  useEffect(() => {
    if (!canShow3D()) return;
    const timer = setTimeout(() => setWanted(true), 400);
    return () => clearTimeout(timer);
  }, []);

  useEffect(() => {
    const observer = new IntersectionObserver(([entry]) => setVisible(entry!.isIntersecting));
    observer.observe(box.current!);
    return () => observer.disconnect();
  }, []);

  return (
    <div
      ref={box} className={`relative aspect-[3/2] border-3 border-ink shadow-hard ${className}`} style={{ background: color }}
      role="group" aria-label={`Picture of ${product.name}`}
    >
      {!ready && <div className="absolute inset-0 p-[6%]"><ShoeDrawing version={shoe} /></div>}
      {wanted && (
        // pan-y: sideways turns the shoe, up and down still scrolls the page
        <div className={`absolute inset-0 cursor-grab touch-pan-y active:cursor-grabbing ${ready ? '' : 'opacity-0'}`}>
          <FallBackToDrawing onError={showDrawing}>
            <Suspense fallback={null}>
              <Shoe3D version={shoe} turning={turning && visible} onReady={showReady} onLost={showDrawing} />
            </Suspense>
          </FallBackToDrawing>
        </div>
      )}
      {ready && (
        <button
          type="button" onClick={() => setTurning(!turning)}
          aria-label={turning ? 'Stop turning' : 'Turn the shoe'} title={turning ? 'Stop turning' : 'Turn the shoe'}
          className="absolute right-2 bottom-2 grid size-11 place-items-center hover:bg-paper"
        >
          <svg viewBox="0 0 20 20" className="size-5" aria-hidden="true">
            {turning ? <path d="M4 3h4v14H4zM12 3h4v14h-4z" /> : <path d="M5 2l13 8-13 8z" />}
          </svg>
        </button>
      )}
    </div>
  );
}

let webGl: boolean | undefined;

function canShow3D() {
  // Asked once, because every answer takes one of the few graphics contexts that a browser hands out.
  webGl ??= document.createElement('canvas').getContext('webgl2') !== null;
  const connection = (navigator as { connection?: { saveData?: boolean } }).connection;
  return webGl && !connection?.saveData;
}

/** A failed download or a broken graphics driver must not take the Buy button down with it. */
class FallBackToDrawing extends Component<{ onError: () => void; children: ReactNode }, { failed: boolean }> {
  override state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  override componentDidCatch(error: unknown) {
    console.warn('Showing a drawing instead of the 3D shoe', error);
    this.props.onError();
  }

  override render() {
    return this.state.failed ? null : this.props.children;
  }
}
