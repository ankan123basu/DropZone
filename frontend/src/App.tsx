import { type ReactNode, useEffect } from 'react';
import { Footer, Header } from './components/Header.tsx';
import { NotFound } from './components/NotFound.tsx';
import { loginPath, navigate, usePath } from './lib/router.tsx';
import { useSession } from './lib/session.ts';
import { AdminPage } from './pages/AdminPage.tsx';
import { AuthPage } from './pages/AuthPage.tsx';
import { DropPage } from './pages/DropPage.tsx';
import { HomePage } from './pages/HomePage.tsx';
import { OpsPage } from './pages/OpsPage.tsx';
import { OrderPage } from './pages/OrderPage.tsx';
import { OrdersPage } from './pages/OrdersPage.tsx';

export function App() {
  const path = usePath();
  return (
    <div className="flex min-h-screen flex-col">
      <Header />
      <main className="mx-auto w-full max-w-6xl grow px-4 pt-4 pb-20 sm:px-6">{page(path)}</main>
      <Footer />
    </div>
  );
}

function page(path: string): ReactNode {
  const [, section, id, ...rest] = path.split('/');
  if (rest.length === 0) {
    // The key gives each drop and order a fresh page, without state left over from the last one.
    if (section === 'drops' && id) return <DropPage key={id} saleId={id} />;
    if (section === 'orders' && id) return <Private><OrderPage key={id} orderId={id} /></Private>;
  }
  switch (path) {
    case '/': return <HomePage />;
    case '/login': return <AuthPage key="login" mode="login" />;
    case '/register': return <AuthPage key="register" mode="register" />;
    case '/orders': return <Private><OrdersPage /></Private>;
    case '/admin': return <Private admin><AdminPage /></Private>;
    case '/ops': return <Private admin><OpsPage /></Private>;
    default: return <NotFound />;
  }
}

/** Only decides what to show. The server checks every request by itself. */
function Private({ admin = false, children }: { admin?: boolean; children: ReactNode }) {
  const session = useSession();
  useEffect(() => {
    if (!session) navigate(loginPath(), { replace: true });
  }, [session]);
  if (!session) return null;
  if (admin && session.role !== 'ADMIN') return <NotFound />;
  return children;
}
