import type { CSSProperties } from 'react';

import type { Particle } from './particles';
import { Pomegranate } from './Pomegranate';

// CSS animations run in the compositor: dozens of flakes cost the page's own script nothing.
const CSS = `
@keyframes vispar-fall {
  0% { transform: translate3d(0, -40px, 0) rotate(-30deg); }
  25% { transform: translate3d(var(--sway), 25vh, 0) rotate(15deg); }
  50% { transform: translate3d(0, 50vh, 0) rotate(60deg); }
  75% { transform: translate3d(calc(var(--sway) * -1), 75vh, 0) rotate(105deg); }
  100% { transform: translate3d(0, calc(100vh + 40px), 0) rotate(150deg); }
}
@media (prefers-reduced-motion: reduce) { .vispar-fall { display: none; } }`;

export function Falling({ pieces, snow = '#FFFFFF' }: { pieces: Particle[]; snow?: string }) {
  return (
    <div aria-hidden style={{ position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, overflow: 'hidden', pointerEvents: 'none' }}>
      <style>{CSS}</style>
      {pieces.map(({ kind, left, size, duration, start, sway, opacity }, i) => (
        <span
          key={`${kind}-${i}`}
          className="vispar-fall"
          style={
            {
              position: 'absolute',
              top: 0,
              left: `${left * 100}%`,
              opacity,
              animation: `vispar-fall ${duration}ms linear ${-Math.round(start * duration)}ms infinite`,
              willChange: 'transform',
              '--sway': `${sway}px`,
              ...(kind === 'snow' ? { width: size, height: size, borderRadius: size, background: snow } : null),
              ...(kind === 'seed' ? { width: size, height: size * 1.3, borderRadius: `${size * 0.3}px ${size}px ${size}px ${size}px`, background: '#E8385C' } : null),
            } as CSSProperties
          }
        >
          {kind === 'pomegranate' ? <Pomegranate size={size} /> : null}
        </span>
      ))}
    </div>
  );
}
