import { useEffect, useState } from 'react';
import { serverNow } from '../api/client.ts';

/** The server's time, updated often enough for a countdown in seconds. */
export function useNow(intervalMs = 250): number {
  const [now, setNow] = useState(serverNow);
  useEffect(() => {
    const timer = setInterval(() => setNow(serverNow()), intervalMs);
    return () => clearInterval(timer);
  }, [intervalMs]);
  return now;
}
