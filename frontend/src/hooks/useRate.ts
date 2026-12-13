import { useEffect, useState } from 'react';

export interface Sample {
  at: number;
  perSecond: number;
}

const KEEP = 60;

/** Turns a growing total into a rate, with the last minute as history. A different id starts over. */
export function useRate(id: string | undefined, total: number | null | undefined, at: number | undefined): Sample[] {
  const [state, setState] = useState<{ id?: string; last?: { at: number; total: number }; samples: Sample[] }>({ samples: [] });

  useEffect(() => {
    if (total === null || total === undefined || at === undefined) return;
    setState((previous) => {
      const last = previous.id === id ? previous.last : undefined;
      if (!last) return { id, last: { at, total }, samples: [] };
      if (at <= last.at) return previous;
      const perSecond = Math.max(0, (total - last.total) / ((at - last.at) / 1000));
      return { id, last: { at, total }, samples: [...previous.samples, { at, perSecond }].slice(-KEEP) };
    });
  }, [id, total, at]);

  return state.id === id ? state.samples : [];
}
