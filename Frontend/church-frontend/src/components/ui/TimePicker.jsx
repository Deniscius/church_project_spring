import React from 'react';
import { formatHeure, formatTime } from '../../utils/formatTime';

const HOURS = Array.from({ length: 17 }, (_, i) => i + 5);
const MINUTES = ['00', '15', '30', '45'];
const at = (hour, minutes) => `${String(hour).padStart(2, '0')}:${minutes}`;

/**
 * Choix d’une heure en deux touches : l’heure, puis les minutes si besoin.
 * value et onChange en « HH:mm ». isAllowed écarte les heures impossibles.
 */
export default function TimePicker({ label, value, onChange, isAllowed = () => true }) {
  const current = formatTime(value) || '';
  const [hour, minutes] = current.split(':');
  // Une heure déjà enregistrée hors des choix courants (6 h 10, 23 h) reste visible.
  const hours = current && !HOURS.includes(Number(hour))
    ? [...HOURS, Number(hour)].sort((a, b) => a - b)
    : HOURS;
  const quarters = current && !MINUTES.includes(minutes) ? [...MINUTES, minutes].sort() : MINUTES;

  return (
    <div className="time-picker" role="group" aria-label={label}>
      <div className="time-hours">
        {hours.map((h) => {
          const first = MINUTES.map((m) => at(h, m)).find(isAllowed);
          return (
            <button
              key={h}
              type="button"
              aria-pressed={current !== '' && Number(hour) === h}
              disabled={!first}
              onClick={() => onChange(first)}
            >
              {`${h}\u00a0h`}
            </button>
          );
        })}
      </div>
      {current ? (
        <div className="time-minutes" role="group" aria-label="Minutes">
          {quarters.map((m) => (
            <button
              key={m}
              type="button"
              aria-pressed={m === minutes}
              disabled={!isAllowed(at(hour, m))}
              onClick={() => onChange(at(hour, m))}
            >
              {formatHeure(at(hour, m))}
            </button>
          ))}
        </div>
      ) : null}
    </div>
  );
}
