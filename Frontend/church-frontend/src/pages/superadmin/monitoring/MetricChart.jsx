import React, { useId, useRef, useState } from 'react';

const WIDTH = 480;
const HEIGHT = 120;

const clock = (value, long) => new Date(value).toLocaleString('fr-FR', long
  ? { weekday: 'short', day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' }
  : { hour: '2-digit', minute: '2-digit' });

/** Une mesure dans le temps, un seul axe. Un trou signifie que le serveur n’a rien mesuré. */
export default function MetricChart({ title, points, field, kind = 'line', unit = '', tone = 'normal', long = false, max: fixedMax }) {
  const titleId = useId();
  const plotRef = useRef(null);
  const [active, setActive] = useState(null);
  const values = points.map((point) => point[field]);
  const known = values.filter((value) => value != null);
  const max = fixedMax || Math.max(1, ...known);
  const step = WIDTH / Math.max(1, points.length);
  const x = (index) => (index + 0.5) * step;
  const y = (value) => HEIGHT - (Math.min(value, max) / max) * (HEIGHT - 6);
  const format = (value) => (value == null ? 'aucune mesure' : `${value.toLocaleString('fr-FR')}${unit}`);

  // Un tracé par suite continue : ne jamais relier les deux bords d’un arrêt.
  const segments = [];
  values.forEach((value, index) => {
    if (value == null) return;
    if (index === 0 || values[index - 1] == null) segments.push([]);
    segments.at(-1).push(`${x(index).toFixed(1)},${y(value).toFixed(1)}`);
  });

  function point(event) {
    const box = plotRef.current.getBoundingClientRect();
    const index = Math.floor(((event.clientX - box.left) / box.width) * points.length);
    setActive(Math.max(0, Math.min(points.length - 1, index)));
  }
  function move(event) {
    const delta = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
    if (!delta) return;
    event.preventDefault();
    setActive((current) => Math.max(0, Math.min(points.length - 1, (current ?? points.length) + delta)));
  }

  return (
    <figure className={`metric-chart metric-chart--${tone}`} aria-labelledby={titleId}>
      <figcaption id={titleId}>
        <strong>{title}</strong>
        <span className="muted" aria-live="polite">
          {active != null && points[active]
            ? `${clock(points[active].at, long)} : ${format(values[active])}`
            : known.length ? `Maximum : ${format(Math.max(...known))}` : 'Aucune mesure'}
        </span>
      </figcaption>
      <div
        ref={plotRef}
        className="metric-chart-plot"
        tabIndex={0}
        role="group"
        aria-label={`${title}. Flèches gauche et droite pour lire chaque valeur.`}
        onPointerMove={point}
        onPointerDown={point}
        onPointerLeave={() => setActive(null)}
        onKeyDown={move}
        onBlur={() => setActive(null)}
      >
        <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} preserveAspectRatio="none" aria-hidden="true">
          <line className="metric-grid" x1="0" x2={WIDTH} y1={HEIGHT / 2} y2={HEIGHT / 2} />
          <line className="metric-axis" x1="0" x2={WIDTH} y1={HEIGHT - 0.5} y2={HEIGHT - 0.5} />
          {kind === 'bar' ? values.map((value, index) => (value ? (
            <rect key={points[index].at} className="metric-bar" x={index * step + step * 0.14} width={step * 0.72} y={y(value)} height={HEIGHT - y(value)} />
          ) : null)) : segments.map((segment) => (segment.length > 1
            ? <polyline key={segment[0]} className="metric-line" points={segment.join(' ')} />
            : <line key={segment[0]} className="metric-line" x1={Number(segment[0].split(',')[0]) - 2} x2={Number(segment[0].split(',')[0]) + 2} y1={segment[0].split(',')[1]} y2={segment[0].split(',')[1]} />))}
          {active != null ? <line className="metric-cursor" x1={x(active)} x2={x(active)} y1="0" y2={HEIGHT} /> : null}
        </svg>
      </div>
      <div className="metric-chart-scale muted" aria-hidden="true">
        <span>{points.length ? clock(points[0].at, long) : ''}</span>
        <span>{points.length ? clock(points.at(-1).at, long) : ''}</span>
      </div>
    </figure>
  );
}
