import React from 'react';
import { LOGO_HALO, LOGO_ROOF, LOGO_TOWER, LOGO_WALLS } from '../ui/logoPaths';

/** Surfaces sous le toit : elles prennent la couleur de la page. */
const INSIDE = 'M512 385C500 408 480 430 455 448L398 488V640H626V488L569 448C544 430 524 408 512 385Z';
const UNDER_ROOF = 'M512 385C500 408 480 430 455 448L370 507V520H654V507L569 448C544 430 524 408 512 385Z';

/** L’église du logo, en grand. Avec roofOnly, un reçu prend la place des murs. */
export default function ChurchArt({ className = '', roofOnly = false }) {
  return (
    <svg
      className={`church-art ${className}`.trim()}
      viewBox={roofOnly ? '362 212 300 306' : '358 212 308 424'}
      aria-hidden="true"
      focusable="false"
    >
      <path className="church-art-ground" d={roofOnly ? UNDER_ROOF : INSIDE} />
      <path className="church-art-halo" d={LOGO_HALO} />
      <path className="church-art-gold" d={LOGO_TOWER} />
      <path className="church-art-gold" d={LOGO_ROOF} />
      {roofOnly ? null : <path className="church-art-walls" d={LOGO_WALLS} />}
    </svg>
  );
}
