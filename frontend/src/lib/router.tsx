import { type ComponentProps, type MouseEvent, useSyncExternalStore } from 'react';

// Six routes do not need a routing library. The browser's history API does the work.

const CHANGED = 'dropzone:navigate';

function subscribe(listener: () => void) {
  window.addEventListener('popstate', listener);
  window.addEventListener(CHANGED, listener);
  return () => {
    window.removeEventListener('popstate', listener);
    window.removeEventListener(CHANGED, listener);
  };
}

export function navigate(to: string, { replace = false } = {}) {
  if (replace) history.replaceState(null, '', to);
  else history.pushState(null, '', to);
  window.scrollTo(0, 0);
  window.dispatchEvent(new Event(CHANGED));
}

export function usePath() {
  return useSyncExternalStore(subscribe, () => location.pathname);
}

export function Link({ href, onClick, ...props }: ComponentProps<'a'> & { href: string }) {
  function follow(event: MouseEvent<HTMLAnchorElement>) {
    onClick?.(event);
    // Leave "open in a new tab" and similar to the browser.
    if (event.defaultPrevented || event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    navigate(href);
  }
  return <a href={href} onClick={follow} {...props} />;
}

export function loginPath() {
  return `/login?next=${encodeURIComponent(location.pathname)}`;
}

/** Where to go after the login. Only paths of this site: the link could come from anywhere. */
export function nextPath() {
  const next = new URLSearchParams(location.search).get('next');
  if (!next) return '/';
  const url = new URL(next, location.origin);
  return url.origin === location.origin ? url.pathname : '/';
}
