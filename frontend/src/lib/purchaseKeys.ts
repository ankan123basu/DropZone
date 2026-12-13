import { ApiError } from '../api/errors.ts';

/**
 * Idempotency keys for buying and paying.
 *
 * A key belongs to one press of the button. It is kept until the server gives a final answer, also across a page
 * reload, so that a retry can never buy or pay a second time.
 */
type KeyStore = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>;

const MAX_ATTEMPTS = 4;

const itemName = (action: string) => `dropzone.key.${action}`;

/** True if an earlier press never got a final answer, so that it may have worked after all. */
export function isUnresolved(action: string, store: KeyStore = sessionStorage): boolean {
  return store.getItem(itemName(action)) !== null;
}

/** For when the outcome became known in another way, such as by finding the order. */
export function markResolved(action: string, store: KeyStore = sessionStorage) {
  store.removeItem(itemName(action));
}

const pause = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

export async function runOnce<T>(
  action: string,
  send: (idempotencyKey: string) => Promise<T>,
  store: KeyStore = sessionStorage,
  wait: (ms: number) => Promise<void> = pause,
): Promise<T> {
  const name = itemName(action);
  const key = store.getItem(name) ?? crypto.randomUUID();
  store.setItem(name, key);

  for (let attempt = 1; ; attempt++) {
    try {
      const result = await send(key);
      store.removeItem(name);
      return result;
    } catch (error) {
      if (!(error instanceof ApiError)) throw error;
      if (error.outcomeUnknown) {
        if (attempt === MAX_ATTEMPTS) throw error;
        // Random, so that buyers who failed together do not all come back together.
        await wait(300 * 2 ** attempt * (0.5 + Math.random() / 2));
        continue;
      }
      // A rate limit or an expired login stopped the request before it was processed. Anything else is a final answer.
      if (error.status !== 429 && error.status !== 401) store.removeItem(name);
      throw error;
    }
  }
}
