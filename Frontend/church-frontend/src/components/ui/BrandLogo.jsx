import React from 'react';
import { LOGO_HALO, LOGO_ROOF, LOGO_TOWER, LOGO_WALLS } from './logoPaths';

const GOLD = 'var(--gold-line, #d79b2d)';

/** Logo Missanye. tone « clair » : murs blancs, pour un fond bleu ou sombre. */
export default function BrandLogo({ size = 40, className = '', alt = 'Missanye', tone = 'couleur' }) {
  return (
    <svg
      className={`brand-logo ${className}`.trim()}
      style={{ height: size, width: 'auto' }}
      viewBox="358 212 308 426"
      role={alt ? 'img' : undefined}
      aria-label={alt || undefined}
      aria-hidden={alt ? undefined : true}
    >
      <path d={LOGO_HALO} fill="none" stroke={GOLD} strokeWidth="10" opacity="0.55" />
      <path fill={GOLD} d={LOGO_TOWER} />
      <path fill={GOLD} d={LOGO_ROOF} />
      <path fill={tone === 'clair' ? '#ffffff' : 'var(--logo-walls, #163a70)'} d={LOGO_WALLS} />
    </svg>
  );
}
