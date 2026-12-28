import React from 'react';
import { formatPart, majuscule } from '../../utils/formatDate';
import { nextMonth, previousMonth } from '../../utils/months';
import Chevron from './Chevron';

/** Mois affiché (« 2027-01 ») et passage au mois voisin. max : dernier mois proposé. */
export default function MonthNav({ month, max, onChange }) {
  return (
    <nav className="month-nav" aria-label="Changer de mois">
      <button type="button" className="btn btn-secondary" aria-label="Mois précédent" onClick={() => onChange(previousMonth(month))}><Chevron /></button>
      <h2 aria-live="polite">{majuscule(formatPart(`${month}-15`, { month: 'long', year: 'numeric' }))}</h2>
      <button type="button" className="btn btn-secondary" aria-label="Mois suivant" disabled={Boolean(max) && month >= max} onClick={() => onChange(nextMonth(month))}><Chevron /></button>
    </nav>
  );
}
