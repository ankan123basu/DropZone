import type { ComponentProps, ReactNode } from 'react';
import { ApiError } from '../api/errors.ts';

const TONES = {
  ink: 'bg-ink text-paper hover:bg-wall',
  go: 'bg-go text-ink hover:bg-white',
  box: 'bg-box text-ink hover:bg-white',
  quiet: 'bg-transparent text-inherit shadow-[inset_0_0_0_2px_currentColor] hover:bg-white/10',
} as const;

export function Button({ tone = 'ink', className = '', ...props }: ComponentProps<'button'> & { tone?: keyof typeof TONES }) {
  return (
    <button
      type="button"
      className={`min-h-12 rounded-sm px-5 text-lg font-bold disabled:cursor-not-allowed disabled:opacity-50 ${TONES[tone]} ${className}`}
      {...props}
    />
  );
}

/** The light label of a shoebox. Everything the buyer has to read or press is on one of these. */
export function Label({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <section className={`label rounded-sm bg-paper p-6 text-ink sm:p-8 ${className}`}>{children}</section>;
}

export function Field({ label, hint, error, ...props }: ComponentProps<'input'> & { label: string; hint?: string; error?: string }) {
  const note = error ?? hint;
  return (
    <label className="block">
      <span className="font-bold">{label}</span>
      <input
        className="mt-1 block min-h-12 w-full rounded-sm bg-white px-3 text-lg text-ink shadow-[inset_0_0_0_2px_var(--color-soft-ink)] aria-invalid:shadow-[inset_0_0_0_2px_var(--color-stop-ink)]"
        aria-invalid={error ? true : undefined}
        {...props}
      />
      {note && <span className={`mt-1 block text-sm ${error ? 'text-stop-ink' : 'text-soft-ink'}`}>{note}</span>}
    </label>
  );
}

/** On a label by default. Use onDark for an error on the page background. */
export function ErrorNote({ error, onDark = false }: { error: unknown; onDark?: boolean }) {
  if (!error) return null;
  const message = error instanceof Error ? error.message : 'Something went wrong.';
  const wait = error instanceof ApiError && error.retryAfterSeconds;
  return (
    <p role="alert" className={`font-bold ${onDark ? 'text-stop' : 'text-stop-ink'}`}>
      {message}
      {wait ? ` Try again in ${wait} ${wait === 1 ? 'second' : 'seconds'}.` : ''}
    </p>
  );
}

export function Loading({ children = 'Loading…' }: { children?: ReactNode }) {
  return <p role="status" className="py-16 text-lg text-dust">{children}</p>;
}
