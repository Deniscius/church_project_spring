import React, { useState } from 'react';
import Chevron from './Chevron';
import { formatJour, formatPart, majuscule } from '../../utils/formatDate';
import { addDays } from '../../utils/celebrationSlots';

const WEEK = ['L', 'M', 'M', 'J', 'V', 'S', 'D'];

const nextMonth = (month, step) => {
  const date = new Date(`${month}-01T12:00:00Z`);
  date.setUTCMonth(date.getUTCMonth() + step);
  return date.toISOString().slice(0, 7);
};

/** Semaines du mois, du lundi au dimanche ; les semaines déjà passées sont retirées. */
function weeksOf(month, min) {
  const first = `${month}-01`;
  const offset = (new Date(`${first}T12:00:00Z`).getUTCDay() + 6) % 7;
  const end = addDays(`${nextMonth(month, 1)}-01`, -1);
  const weeks = [];
  for (let monday = addDays(first, -offset); monday <= end; monday = addDays(monday, 7)) {
    if (addDays(monday, 6) >= min) weeks.push(Array.from({ length: 7 }, (_, i) => addDays(monday, i)));
  }
  return weeks;
}

/**
 * Calendrier d’un mois. Seuls les jours disponibles se touchent.
 * La dernière semaine va jusqu’au dimanche, même si le mois suivant commence.
 * marked : autres jours à mettre en évidence (suite de messes).
 */
export default function MonthCalendar({ value, onSelect, isAvailable, min, max, marked = [] }) {
  const [month, setMonth] = useState((value || min).slice(0, 7));
  const weeks = weeksOf(month, min);
  const empty = !weeks.flat().some((iso) => iso.slice(0, 7) >= month && isAvailable(iso));

  return (
    <div className="calendar">
      <div className="calendar-head">
        <button
          type="button"
          aria-label="Mois précédent"
          disabled={month <= min.slice(0, 7)}
          onClick={() => setMonth(nextMonth(month, -1))}
        >
          <Chevron back />
        </button>
        <h2 aria-live="polite">{majuscule(formatPart(`${month}-01`, { month: 'long', year: 'numeric' }))}</h2>
        <button
          type="button"
          aria-label="Mois suivant"
          disabled={month >= max.slice(0, 7)}
          onClick={() => setMonth(nextMonth(month, 1))}
        >
          <Chevron />
        </button>
      </div>
      <div className="calendar-grid">
        {WEEK.map((letter, index) => <span key={index} className="calendar-letter" aria-hidden="true">{letter}</span>)}
        {weeks.flat().map((iso) => (iso.slice(0, 7) >= month ? (
          <button
            key={iso}
            type="button"
            className={`calendar-day${marked.includes(iso) ? ' is-marked' : ''}`}
            aria-label={formatJour(iso)}
            aria-pressed={iso === value}
            disabled={!isAvailable(iso)}
            onClick={() => onSelect(iso)}
          >
            {Number(iso.slice(8))}
          </button>
        ) : <span key={iso} />))}
      </div>
      {empty ? <p className="muted">Pas de messe à demander ce mois-ci.</p> : null}
    </div>
  );
}
