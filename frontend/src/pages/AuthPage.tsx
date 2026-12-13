import { useMutation } from '@tanstack/react-query';
import type { FormEvent } from 'react';
import { api } from '../api/endpoints.ts';
import { ApiError } from '../api/errors.ts';
import { Button, ErrorNote, Field, Label } from '../components/ui.tsx';
import { useTitle } from '../hooks/useTitle.ts';
import { Link, navigate, nextPath } from '../lib/router.tsx';
import { startSession } from '../lib/session.ts';

export function AuthPage({ mode }: { mode: 'login' | 'register' }) {
  const registering = mode === 'register';
  useTitle(registering ? 'Create an account' : 'Log in');

  const submit = useMutation({
    mutationFn: registering ? api.register : api.login,
    onSuccess: (session) => {
      const next = nextPath();
      startSession(session);
      navigate(next, { replace: true });
    },
  });

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    submit.mutate({ email: String(form.get('email')).trim(), password: String(form.get('password')) });
  }

  const fieldError = (name: string) =>
    submit.error instanceof ApiError ? submit.error.fieldErrors.find((e) => e.field?.startsWith(name))?.message : undefined;

  return (
    <div className="mx-auto max-w-md py-8">
      <h1 className="display mb-6 text-5xl">{registering ? 'Create an account' : 'Log in'}</h1>
      <Label>
        <form onSubmit={onSubmit} className="space-y-5">
          <Field label="Email" name="email" type="email" autoComplete="email" required maxLength={255} error={fieldError('email')} />
          <Field
            label="Password" name="password" type="password" required minLength={registering ? 8 : undefined}
            autoComplete={registering ? 'new-password' : 'current-password'}
            hint={registering ? 'At least 8 characters' : undefined} error={fieldError('password')}
          />
          <ErrorNote error={submit.error} />
          <Button type="submit" className="w-full" disabled={submit.isPending}>
            {registering ? 'Create account' : 'Log in'}
          </Button>
        </form>
      </Label>
      <p className="mt-6 text-dust">
        {registering ? 'Already have an account? ' : 'New here? '}
        <Link href={(registering ? '/login' : '/register') + location.search} className="font-bold text-paper underline">
          {registering ? 'Log in' : 'Create an account'}
        </Link>
      </p>
    </div>
  );
}
