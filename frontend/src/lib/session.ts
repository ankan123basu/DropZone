import { useSyncExternalStore } from 'react';
import type { Session } from '../api/types.ts';

interface StoredSession extends Session {
  expiresAt: number;
}

const KEY = 'dropzone.session';
const listeners = new Set<() => void>();
let session = read();

function read(): StoredSession | null {
  try {
    const stored = JSON.parse(localStorage.getItem(KEY) ?? 'null') as StoredSession | null;
    return stored && stored.expiresAt > Date.now() ? stored : null;
  } catch {
    // Damaged or blocked storage only means that the user has to log in again.
    return null;
  }
}

function set(next: StoredSession | null) {
  session = next;
  if (next) localStorage.setItem(KEY, JSON.stringify(next));
  else localStorage.removeItem(KEY);
  listeners.forEach((listener) => listener());
}

// Logging out in one tab logs out the others.
window.addEventListener('storage', (event) => {
  if (event.key !== KEY && event.key !== null) return;
  session = read();
  listeners.forEach((listener) => listener());
});

export function currentSession() {
  return session;
}

export function startSession(next: Session) {
  set({ ...next, expiresAt: Date.now() + next.expiresInSeconds * 1000 });
}

export function clearSession() {
  set(null);
}

export function useSession() {
  return useSyncExternalStore((listener) => {
    listeners.add(listener);
    return () => listeners.delete(listener);
  }, currentSession);
}
