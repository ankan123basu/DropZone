import { useLayoutEffect } from 'react';

/** Tints the page with the colour of a drop. Without a colour the page keeps its neutral one. */
export function useDropColor(color: string | undefined) {
  // Before the browser paints, so that the neutral colour does not flash up first.
  useLayoutEffect(() => {
    if (!color) return;
    const { style } = document.documentElement;
    style.setProperty('--drop', color);
    return () => {
      style.removeProperty('--drop');
    };
  }, [color]);
}
