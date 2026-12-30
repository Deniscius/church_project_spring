import React from 'react';
import { parishTodayIso } from '../../../utils/parishCalendar';
import AppInput from '../../ui/AppInput';
import CheckLine from '../../ui/CheckLine';

/** Stagiaire au secrétariat : le compte s’arrête tout seul après le dernier jour. value : null, '' ou une date. */
export default function InternFields({ value, onChange }) {
  const today = parishTodayIso();
  const nextYear = `${Number(today.slice(0, 4)) + 1}${today.slice(4)}`;
  return (
    <>
      <CheckLine label="Stagiaire" hint="Son accès s’arrête tout seul après le dernier jour." checked={value !== null} onChange={(checked) => onChange(checked ? '' : null)} />
      {value !== null ? (
        <div className="form-field">
          <label htmlFor="team-intern-end">Dernier jour du stage</label>
          <AppInput id="team-intern-end" type="date" min={value && value < today ? value : today} max={nextYear} value={value} onChange={(event) => onChange(event.target.value)} />
        </div>
      ) : null}
    </>
  );
}
