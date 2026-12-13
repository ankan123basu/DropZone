import { clearSession, currentSession } from '../lib/session.ts';
import { ApiError, type Problem } from './errors.ts';

export const API_URL: string = import.meta.env.VITE_API_URL ?? '';

// Countdowns follow the server's clock, because the server decides when a sale opens and when an order expires.
let clockOffsetMs = 0;

export function serverNow(): number {
  return Date.now() + clockOffsetMs;
}

function syncClock(response: Response) {
  const date = response.headers.get('Date');
  if (!date) return;
  // The header has a resolution of one second, so a smaller difference means nothing.
  const offset = Date.parse(date) + 500 - Date.now();
  clockOffsetMs = Math.abs(offset) > 2000 ? offset : 0;
}

interface Options {
  method?: 'GET' | 'POST';
  body?: unknown;
  idempotencyKey?: string;
}

export async function request<T>(path: string, { method = 'GET', body, idempotencyKey }: Options = {}): Promise<T> {
  const session = currentSession();
  const headers: Record<string, string> = {};
  if (session) headers.Authorization = `Bearer ${session.accessToken}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;

  let response: Response;
  try {
    response = await fetch(`${API_URL}/api${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(15_000),
    });
  } catch {
    throw new ApiError(0);
  }
  syncClock(response);

  if (!response.ok) {
    // A proxy's error page is not JSON. The status alone is enough then.
    const problem = (await response.json().catch(() => ({}))) as Problem;
    // The token ended or was rejected. A 401 from the login form itself arrives without a session.
    if (response.status === 401 && session) clearSession();
    const retryAfter = Number(response.headers.get('Retry-After'));
    throw new ApiError(response.status, problem, retryAfter > 0 ? retryAfter : null);
  }
  return (await response.json()) as T;
}
