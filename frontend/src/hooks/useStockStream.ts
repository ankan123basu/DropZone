import { useEffect, useState } from 'react';
import { API_URL } from '../api/client.ts';
import type { StockUpdate } from '../api/types.ts';

const RECONNECT_MS = 5000;

/** Live stock of one sale. Null until the first update arrives. */
export function useStockStream(saleId: string | undefined): StockUpdate | null {
  const [update, setUpdate] = useState<StockUpdate | null>(null);

  useEffect(() => {
    setUpdate(null);
    if (!saleId) return;
    let source: EventSource;
    let timer: ReturnType<typeof setTimeout> | undefined;

    function connect() {
      source = new EventSource(`${API_URL}/api/sales/${saleId}/stream`);
      source.addEventListener('stock', (event) => setUpdate(JSON.parse(event.data) as StockUpdate));
      source.addEventListener('error', () => {
        // The browser reconnects after a lost connection, but gives up for good after an error status such as 503.
        if (source.readyState === EventSource.CLOSED) {
          clearTimeout(timer);
          timer = setTimeout(connect, RECONNECT_MS);
        }
      });
    }

    connect();
    return () => {
      clearTimeout(timer);
      source.close();
    };
  }, [saleId]);

  return update;
}
