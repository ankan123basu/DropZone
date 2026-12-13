import { useLayoutEffect } from 'react';

/** Floods the page with the colour of a drop. Without a colour the page keeps its neutral one. */
export function usePageColor(color: string | undefined) {
  // Before the browser paints, so that the neutral colour does not flash up first.
  useLayoutEffect(() => {
    if (!color) return;
    const { style } = document.documentElement;
    style.setProperty('--page', color);
    return () => {
      style.removeProperty('--page');
    };
  }, [color]);
}
