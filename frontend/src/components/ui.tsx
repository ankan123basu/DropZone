import type { ComponentProps, ReactNode } from 'react';
import { ApiError } from '../api/errors.ts';

const TONES = {
  go: 'bg-go',
  plain: 'bg-paper',
  stop: 'bg-stop',
} as const;

export const BUTTON = 'pressable inline-flex min-h-12 items-center justify-center border-3 border-ink px-5 text-lg font-bold text-ink';

export function Button({ tone = 'go', className = '', ...props }: ComponentProps<'button'> & { tone?: keyof typeof TONES }) {
  return (
    <button
      type="button"
      className={`${BUTTON} disabled:cursor-not-allowed disabled:bg-[#ddd] disabled:text-[#555] ${TONES[tone]} ${className}`}
      {...props}
    />
  );
}

/** Everything that the visitor has to read or press lies on one of these. */
export function Card({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <section className={`border-3 border-ink bg-paper p-5 shadow-hard sm:p-7 ${className}`}>{children}</section>;
}

export function Tag({ tone = 'plain', children }: { tone?: 'go' | 'wait' | 'stop' | 'plain'; children: ReactNode }) {
  const color = { go: 'bg-go', wait: 'bg-wait', stop: 'bg-stop', plain: 'bg-paper' }[tone];
  return <span className={`inline-block w-fit border-2 border-ink px-2 font-bold text-ink ${color}`}>{children}</span>;
}

export function Field({ label, hint, error, ...props }: ComponentProps<'input'> & { label: string; hint?: string; error?: string }) {
  const note = error ?? hint;
  return (
    <label className="block">
      <span className="font-bold">{label}</span>
      <input
        className="mt-1 block min-h-12 w-full border-3 border-ink bg-paper px-3 text-lg text-ink focus:bg-[#fff6cf] aria-invalid:border-stop-ink"
        aria-invalid={error ? true : undefined}
        {...props}
      />
      {note && <span className={`mt-1 block text-sm ${error ? 'font-bold text-stop-ink' : 'text-soft'}`}>{note}</span>}
    </label>
  );
}

/** On a card by default. Use onPage for an error directly on the coloured page, where red text would be hard to read. */
export function ErrorNote({ error, onPage = false }: { error: unknown; onPage?: boolean }) {
  if (!error) return null;
  const message = error instanceof Error ? error.message : 'Something went wrong.';
  const wait = error instanceof ApiError && error.retryAfterSeconds;
  return (
    <p role="alert" className={`font-bold text-stop-ink ${onPage ? 'mt-4 w-fit border-3 border-ink bg-paper px-4 py-2' : ''}`}>
      {message}
      {wait ? ` Try again in ${wait} ${wait === 1 ? 'second' : 'seconds'}.` : ''}
    </p>
  );
}

export function Loading({ children = 'Loading…' }: { children?: ReactNode }) {
  return <p role="status" className="py-16 text-lg font-bold">{children}</p>;
}
