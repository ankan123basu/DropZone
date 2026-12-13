import { useState } from 'react';
import type { Sample } from '../hooks/useRate.ts';

const SLOTS = 60;
const HEIGHT = 140;

/** The top of the axis: a round number at or above the highest bar, so that the scale does not jump every second. */
function axisTop(max: number) {
  return [10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10_000].find((step) => step >= max) ?? max;
}

const rate = (value: number) => Math.round(value).toLocaleString('en-IN');

export function RateChart({ samples, color }: { samples: Sample[]; color: string }) {
  const [hovered, setHovered] = useState<number | null>(null);
  const peak = Math.max(0, ...samples.map((s) => s.perSecond));
  const top = axisTop(peak);
  // The newest bar is always at the right edge.
  const offset = SLOTS - samples.length;
  const shown = hovered === null ? null : samples[hovered - offset];

  return (
    <figure>
      <figcaption className="flex flex-wrap items-baseline justify-between gap-x-4">
        <span className="text-xl font-bold">Pairs reserved per second</span>
        <span>
          {shown
            ? `${rate(shown.perSecond)} per second at ${new Date(shown.at).toLocaleTimeString('en-IN')}`
            : `Highest in the last minute: ${rate(peak)}`}
        </span>
      </figcaption>
      <div className="mt-3 flex gap-2">
        <svg
          viewBox={`0 0 ${SLOTS * 10} ${HEIGHT}`} preserveAspectRatio="none" className="h-36 min-w-0 flex-1" role="img"
          aria-label={`Pairs reserved per second during the last minute. The highest was ${rate(peak)}.`}
          onMouseLeave={() => setHovered(null)}
        >
          {[0, 0.5, 1].map((line) => (
            <line
              key={line} x1="0" x2={SLOTS * 10} y1={1 + line * (HEIGHT - 2)} y2={1 + line * (HEIGHT - 2)}
              stroke="#bbb" strokeWidth="1" vectorEffect="non-scaling-stroke"
            />
          ))}
          {samples.map((sample, i) => {
            const height = (sample.perSecond / top) * (HEIGHT - 2);
            return (
              <rect
                key={sample.at} x={(i + offset) * 10 + 1} width="8" y={HEIGHT - 1 - height} height={height}
                fill={color} stroke="black" strokeWidth="1.5" vectorEffect="non-scaling-stroke" opacity={hovered === null || hovered === i + offset ? 1 : 0.5}
              />
            );
          })}
          {/* Full-height targets, because most bars are too small to point at */}
          {Array.from({ length: SLOTS }, (_, i) => (
            <rect key={i} x={i * 10} width="10" height={HEIGHT} fill="transparent" onMouseEnter={() => setHovered(i)} />
          ))}
        </svg>
        <div className="flex w-10 flex-col justify-between text-sm leading-none" aria-hidden="true">
          <span>{rate(top)}</span><span>{rate(top / 2)}</span><span>0</span>
        </div>
      </div>
      <div className="mt-1 flex justify-between pr-12 text-sm" aria-hidden="true"><span>1 minute ago</span><span>Now</span></div>
    </figure>
  );
}
