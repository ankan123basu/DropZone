import { useQueryClient } from '@tanstack/react-query';
import { Link, loginPath, navigate, usePath } from '../lib/router.tsx';
import { clearSession, useSession } from '../lib/session.ts';

function NavLink({ href, children }: { href: string; children: string }) {
  const current = usePath() === href;
  return (
    <Link
      href={href}
      aria-current={current ? 'page' : undefined}
      className="flex min-h-11 items-center underline-offset-8 hover:underline aria-[current=page]:underline aria-[current=page]:decoration-box aria-[current=page]:decoration-4"
    >
      {children}
    </Link>
  );
}

export function Header() {
  const session = useSession();
  const queryClient = useQueryClient();

  function logOut() {
    clearSession();
    // The next person on this device must not see the last one's orders.
    queryClient.clear();
    navigate('/');
  }

  return (
    <header className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-6 gap-y-1 px-4 py-4 sm:px-6">
      <Link href="/" className="display mr-auto py-2 text-3xl">DropZone</Link>
      <nav aria-label="Main" className="flex flex-wrap items-center gap-x-6">
        <NavLink href="/">Drops</NavLink>
        {session && <NavLink href="/orders">My orders</NavLink>}
        {session?.role === 'ADMIN' && (
          <>
            <NavLink href="/admin">Admin</NavLink>
            <NavLink href="/ops">Live dashboard</NavLink>
          </>
        )}
        {session
          ? <button type="button" onClick={logOut} className="min-h-11 text-dust hover:text-paper">Log out</button>
          : <Link href={loginPath()} className="flex min-h-11 items-center font-bold text-go hover:underline">Log in</Link>}
      </nav>
    </header>
  );
}
