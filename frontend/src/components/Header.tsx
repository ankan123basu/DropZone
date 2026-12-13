import { useQueryClient } from '@tanstack/react-query';
import { Link, loginPath, navigate, usePath } from '../lib/router.tsx';
import { clearSession, useSession } from '../lib/session.ts';

const ITEM = 'flex min-h-11 items-center px-2 font-bold sm:px-3';

function NavLink({ href, children }: { href: string; children: string }) {
  const current = usePath() === href;
  return (
    <Link
      href={href}
      aria-current={current ? 'page' : undefined}
      className={`${ITEM} hover:bg-wait aria-[current=page]:bg-ink aria-[current=page]:text-paper`}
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
    <header className="border-b-3 border-ink bg-paper">
      <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-6 gap-y-1 px-4 py-2 sm:px-6">
        <Link href="/" className="display mr-auto py-2 text-2xl sm:text-3xl">DropZone</Link>
        <nav aria-label="Main" className="-mx-2 flex flex-wrap items-center sm:mx-0">
          <NavLink href="/">Drops</NavLink>
          {session && <NavLink href="/orders">My orders</NavLink>}
          {session?.role === 'ADMIN' && (
            <>
              <NavLink href="/admin">Admin</NavLink>
              <NavLink href="/ops">Live dashboard</NavLink>
            </>
          )}
          {session
            ? <button type="button" onClick={logOut} className={`${ITEM} hover:bg-wait`}>Log out</button>
            : <Link href={loginPath()} className={`${ITEM} ml-2 border-3 border-ink bg-go hover:bg-wait`}>Log in</Link>}
        </nav>
      </div>
    </header>
  );
}

export function Footer() {
  return (
    <footer className="border-t-3 border-ink bg-paper">
      <p className="mx-auto max-w-6xl px-4 py-5 sm:px-6">
        A demo shop. No money is taken and nothing is shipped. The 3D shoe is{' '}
        <a className="font-bold underline" href="https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/MaterialsVariantsShoe">
          Materials Variants Shoe
        </a>{' '}
        by Shopify, compressed, under{' '}
        <a className="font-bold underline" href="https://creativecommons.org/licenses/by/4.0/">CC BY 4.0</a>.
      </p>
    </footer>
  );
}
