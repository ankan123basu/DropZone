import type { ShoeVersion } from '../lib/boxes.ts';

// One drawing per version of the 3D shoe, in roughly the same colours
const COLORS = { midnight: '#2a7fae', beach: '#d9a9a7', street: '#4a4a4a' } satisfies Record<ShoeVersion, string>;

/** Stands in for the 3D shoe while that loads, and where it cannot be shown. */
export function ShoeDrawing({ version }: { version: ShoeVersion }) {
  const color = COLORS[version];
  const shade = `color-mix(in oklab, ${color}, black 28%)`;
  const light = `color-mix(in oklab, ${color}, white 45%)`;
  return (
    <svg viewBox="40 60 580 270" className="size-full" aria-hidden="true">
      <ellipse cx="345" cy="314" rx="275" ry="10" fill="black" />
      <g stroke="black" strokeWidth="5" strokeLinejoin="round">
      {/* Tongue and collar lining, behind the upper */}
      <path d="M196 148 L226 78 Q250 68 272 88 L300 140 Z" fill={light} />
      <path d="M96 112 Q112 92 140 98 Q176 138 232 126 L226 160 L104 160 Z" fill={shade} />
      {/* Upper */}
      <path
        d="M84 268 Q72 176 96 112 Q106 104 118 112 Q158 160 236 128 L262 112 Q288 104 304 128 Q356 188 452 200 Q566 212 592 268 Z"
        fill={color}
      />
      {/* Heel counter and toe cap */}
      <path d="M84 268 Q76 206 88 148 Q142 190 152 268 Z" fill={shade} />
      <path d="M470 268 Q474 222 498 209 Q574 222 592 268 Z" fill={shade} />
      {/* Side band, widening towards the heel */}
      <path d="M146 222 Q262 250 372 176 L394 187 Q292 290 152 256 Z" fill={light} />
      {/* Laces */}
      <g stroke="#f5f1ea" strokeWidth="9" strokeLinecap="round">
        <path d="M252 124 L286 108" />
        <path d="M272 146 L308 128" />
        <path d="M298 166 L332 148" />
        <path d="M328 182 L360 165" />
      </g>
      {/* Midsole and outsole */}
      <path d="M72 262 H596 Q616 268 606 288 Q600 302 572 302 H98 Q70 302 68 280 Z" fill="#f5f1ea" />
      <path d="M70 290 Q76 308 100 308 H570 Q596 308 605 291 Q590 297 570 297 H100 Q80 297 70 290 Z" fill={shade} />
      </g>
    </svg>
  );
}
