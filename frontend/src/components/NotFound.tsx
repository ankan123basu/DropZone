import { ApiError } from '../api/errors.ts';
import { useTitle } from '../hooks/useTitle.ts';
import { Link } from '../lib/router.tsx';
import { ErrorNote } from './ui.tsx';

export function NotFound({ what = 'page' }: { what?: 'page' | 'drop' | 'order' }) {
  useTitle('Not found');
  return (
    <div className="py-16">
      <h1 className="display text-5xl sm:text-6xl">This {what} does not exist</h1>
      <p className="mt-4 text-lg">
        <Link href="/" className="font-bold underline">See the drops</Link>
      </p>
    </div>
  );
}

/** For a page whose content could not be loaded. A malformed ID in the link gives a 400. */
export function LoadError({ error, what }: { error: unknown; what: 'drop' | 'order' }) {
  if (error instanceof ApiError && (error.status === 404 || error.status === 400)) return <NotFound what={what} />;
  return <div className="py-16"><ErrorNote error={error} onDark /></div>;
}
